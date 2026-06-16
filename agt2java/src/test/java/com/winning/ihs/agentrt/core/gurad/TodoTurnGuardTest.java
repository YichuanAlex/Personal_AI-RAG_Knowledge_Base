package com.winning.ihs.agentrt.core.gurad;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.core.gurad.TodoTurnGuard;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.msg.part.ToolState;
import com.winning.ihs.agentrt.core.project.StorageTestSupport;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class TodoTurnGuardTest {

    @TempDir
    Path tempDir;

    private AutoCloseable storageScope;
    private String originalLanguage;

    @BeforeEach
    void setUp() throws Exception {
        originalLanguage = AgentRTProp.INSTANCE.getLanguage();
        storageScope = StorageTestSupport.isolate(tempDir);
    }

    @AfterEach
    void tearDown() throws Exception {
        AgentRTProp.INSTANCE.setLanguage(originalLanguage);
        SessionTodo.getTodoStore().clear();
        if (storageScope != null) {
            storageScope.close();
        }
    }

    @Test
    void parseExecutionPromptExtractsStepAndContent() {
        String prompt = """
                你现在只执行第 3/3 条待办。
                严格约束：
                当前待办：分析测试覆盖
                """;
        TodoTurnGuard.ExecutionPrompt parsed = TodoTurnGuard.parseExecutionPrompt(prompt);
        assertThat(parsed).isNotNull();
        assertThat(parsed.step()).isEqualTo(3);
        assertThat(parsed.total()).isEqualTo(3);
        assertThat(parsed.todoContent()).isEqualTo("分析测试覆盖");
    }

    @Test
    void claimsAllBatchCompleteDetectsWholePlanCompletion() {
        assertThat(TodoTurnGuard.claimsAllBatchComplete("🎉 全部 3 条待办已执行完毕！")).isTrue();
        assertThat(TodoTurnGuard.claimsAllBatchComplete("## 待办 3/3 执行结果：测试分析")).isFalse();
    }

    @Test
    void shouldNudgeWhenClaimingAllDoneOnNonFinalStep() {
        SessionTodo.update("session-a", List.of(
                todo("A", "completed"),
                todo("B", "in_progress")
        ));
        String userText = "你现在只执行第 1/3 条待办。\n当前待办：A";
        ChatMessage assistant = textAssistant("全部 3 条待办均已执行完毕");

        assertThat(TodoTurnGuard.shouldNudgeForPrematureBatchCompletion(
                "session-a", userText, assistant, false, 0)).isTrue();
    }

    @Test
    void enrichExecutionPromptAddsSnapshotAndConstraints() {
        AgentRTProp.INSTANCE.setLanguage("zh");
        SessionTodo.update("session-b", List.of(
                todo("first", "completed"),
                todo("second", "in_progress")
        ));
        String base = "你现在只执行第 2/2 条待办。\n当前待办：second";
        String enriched = TodoTurnGuard.enrichExecutionPrompt("session-b", base);

        assertThat(enriched).contains("【待办队列状态");
        assertThat(enriched).contains("[completed]");
        assertThat(enriched).contains("[in_progress]");
        assertThat(enriched).contains("禁止宣称「全部待办已完成」");
    }

    @Test
    void enrichExecutionPromptUsesEnglishWhenLanguageIsEn() {
        AgentRTProp.INSTANCE.setLanguage("en");
        SessionTodo.update("session-en", List.of(todo("task", "in_progress")));
        String base = "You are now executing todo step 1/1.\nCurrent todo: task";
        String enriched = TodoTurnGuard.enrichExecutionPrompt("session-en", base);
        assertThat(enriched).contains("[Todo queue snapshot");
        assertThat(enriched).contains("Strict constraints (system appended)");
    }

    @Test
    void tryCompleteMatchingInProgressTodoMarksCompleted() {
        SessionTodo.Info t1 = todo("done", "completed");
        SessionTodo.Info t2 = todo("current task", "in_progress");
        t2.setId("todo-current");
        SessionTodo.update("session-c", List.of(t1, t2));

        SessionTodo.UpdateResult result = TodoTurnGuard.tryCompleteMatchingInProgressTodo(
                "session-c", "current task");

        assertThat(result.isOk()).isTrue();
        SessionTodo.Info updated = SessionTodo.get("session-c").get(1);
        assertThat(updated.getStatus()).isEqualTo("completed");
    }

    @Test
    void tryCompleteSucceedsWhenSingleInProgressAfterNormalize() {
        // normalizeSingleInProgress 会降级多余 in_progress 为 pending，
        // 所以实际场景中不会出现多个 in_progress。此处验证只有一个 in_progress 时能正常完成。
        SessionTodo.Info t1 = todo("a", "pending");
        t1.setId("a");
        SessionTodo.Info t2 = todo("b", "in_progress");
        t2.setId("b");
        SessionTodo.update("session-norm", List.of(t1, t2));

        SessionTodo.UpdateResult result = TodoTurnGuard.tryCompleteMatchingInProgressTodo("session-norm", "b");
        assertThat(result.isOk()).isTrue();
    }

    @Test
    void claimsMultipleItemCompletionDetectsRepeatedCheckmarks() {
        String text = "✅ **ok1** — 已完成！\n✅ **ok2** — 已完成！\n✅ **ok3** — 已完成！";
        assertThat(TodoTurnGuard.claimsMultipleItemCompletion(text)).isTrue();
    }

    @Test
    void shouldTrimPostHandoffHallucinationWhenTodosStillPending() {
        SessionTodo.update("session-e", List.of(
                todo("ok1", "pending"),
                todo("ok2", "pending"),
                todo("ok3", "pending")
        ));
        ChatMessage assistant = orchestrateAssistant(
                "三个待办已创建并已启动自动执行！",
                "✅ **ok1** — 已完成！\n✅ **ok2** — 已完成！\n✅ **ok3** — 已完成！");
        assertThat(TodoTurnGuard.shouldTrimPostHandoffHallucination(
                "session-e", "帮我生成三个待办并自动执行", assistant)).isTrue();
        TodoTurnGuard.trimPostHandoffHallucinatedText(assistant);
        assertThat(TodoTurnGuard.extractAssistantText(assistant))
                .doesNotContain("ok2")
                .contains("三个待办已创建");
    }

    private static ChatMessage orchestrateAssistant(String before, String after) {
        ChatMessage assistant = new ChatMessage();
        assistant.setInfo(new MessageInfo());
        assistant.setParts(new ArrayList<>());

        MessagePart textBefore = new MessagePart();
        textBefore.setType(MsgPartType.TEXT);
        textBefore.setText(before);
        assistant.getParts().add(textBefore);

        MessagePart tool = new MessagePart();
        tool.setType(MsgPartType.TOOL);
        tool.setTool("todo_orchestrate");
        tool.setState(ToolState.completed(Map.of("action", "start"), "{\"started\":true}", "", null, System.currentTimeMillis()));
        assistant.getParts().add(tool);

        MessagePart textAfter = new MessagePart();
        textAfter.setType(MsgPartType.TEXT);
        textAfter.setText(after);
        assistant.getParts().add(textAfter);
        return assistant;
    }

    private static SessionTodo.Info todo(String content, String status) {
        SessionTodo.Info info = new SessionTodo.Info(content);
        info.setId(UUID.randomUUID().toString());
        info.setStatus(status);
        return info;
    }

    private static ChatMessage textAssistant(String text) {
        ChatMessage assistant = new ChatMessage();
        assistant.setInfo(new MessageInfo());
        assistant.setParts(new ArrayList<>());
        MessagePart part = new MessagePart();
        part.setType(MsgPartType.TEXT);
        part.setText(text);
        assistant.getParts().add(part);
        return assistant;
    }
}
