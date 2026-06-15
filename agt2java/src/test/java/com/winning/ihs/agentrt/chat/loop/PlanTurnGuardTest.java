package com.winning.ihs.agentrt.chat.loop;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.chat.loop.PlanTurnGuard;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.msg.part.ToolState;
import com.winning.ihs.agentrt.core.project.StorageTestSupport;
import com.winning.ihs.agentrt.sess.content.PlanTransitionStore;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;

class PlanTurnGuardTest {

    @TempDir
    Path tempDir;

    private AutoCloseable storageScope;

    @BeforeEach
    void setUp() throws Exception {
        storageScope = StorageTestSupport.isolate(tempDir);
    }

    @AfterEach
    void tearDown() throws Exception {
        SessionTodo.getTodoStore().clear();
        if (storageScope != null) {
            storageScope.close();
        }
    }

    @Test
    void planEnterTodoFallbackParsesOutputList() {
        String request = "请调用 plan_enter 进入规划模式。生成三个待办，输出 Ok1，OK2，OK3，然后执行plan_exit;";
        PlanTransitionStore.rememberPlanEnter("session-plan-enter", "build", request);
        assertThat(PlanTurnGuard.parsePlanTodoContentsFromRequest(request))
                .containsExactly("Ok1", "OK2", "OK3");
        assertThat(PlanTurnGuard.applyPlanEnterTodoFallback("session-plan-enter")).isTrue();
        assertThat(SessionTodo.get("session-plan-enter")).hasSize(3);
    }

    @Test
    void planEnterTodoFallbackIsIdempotentByContent() {
        String request = "请调用 plan_enter 进入规划模式。生成三个待办，输出 Ok1，OK2，OK3，然后执行plan_exit;";
        PlanTransitionStore.rememberPlanEnter("session-plan-idempotent", "build", request);
        assertThat(PlanTurnGuard.applyPlanEnterTodoFallback("session-plan-idempotent")).isTrue();
        assertThat(SessionTodo.get("session-plan-idempotent")).hasSize(3);
        assertThat(PlanTurnGuard.applyPlanEnterTodoFallback("session-plan-idempotent")).isFalse();
        assertThat(SessionTodo.get("session-plan-idempotent")).hasSize(3);
    }

    @Test
    void planEnterTodoFallbackOnlyAddsMissingContents() {
        String request = "请调用 plan_enter 进入规划模式。生成三个待办，输出 Ok1，OK2，OK3，然后执行plan_exit;";
        PlanTransitionStore.rememberPlanEnter("session-plan-partial", "build", request);
        SessionTodo.add("session-plan-partial", java.util.List.of(todo("Ok1", "pending")));
        assertThat(PlanTurnGuard.needsPlanEnterTodoFallback("session-plan-partial")).isTrue();
        assertThat(PlanTurnGuard.applyPlanEnterTodoFallback("session-plan-partial")).isTrue();
        assertThat(SessionTodo.get("session-plan-partial")).hasSize(3);
    }

    @Test
    void explicitTodoWriteFallbackParsesQuotedContents() {
        String userText = "请只调用 todo_add 一次，3 条 content：「回复 OK1」「回复 OK2」「回复 OK3」。";
        assertThat(PlanTurnGuard.isExplicitTodoWriteRequest(userText)).isTrue();
        assertThat(PlanTurnGuard.parseExplicitTodoContents(userText))
                .containsExactly("回复 OK1", "回复 OK2", "回复 OK3");
        assertThat(PlanTurnGuard.applyExplicitTodoWriteFallback("session-fallback", userText)).isTrue();
        assertThat(SessionTodo.get("session-fallback")).hasSize(3);
    }

    @Test
    void allTodosCompletedWhenEveryItemDone() {
        SessionTodo.update("session-done", java.util.List.of(
                todo("A", "completed"),
                todo("B", "done")
        ));
        assertThat(PlanTurnGuard.allTodosCompleted("session-done")).isTrue();
    }

    @Test
    void allTodosCompletedFalseWhenPendingRemains() {
        SessionTodo.update("session-pending", java.util.List.of(
                todo("A", "completed"),
                todo("B", "pending")
        ));
        assertThat(PlanTurnGuard.allTodosCompleted("session-pending")).isFalse();
    }

    private static SessionTodo.Info todo(String content, String status) {
        SessionTodo.Info info = new SessionTodo.Info(content);
        info.setStatus(status);
        return info;
    }

    @Test
    void conversationalOnlyMatchesGreeting() {
        assertThat(PlanTurnGuard.isConversationalOnly("你好")).isTrue();
        assertThat(PlanTurnGuard.isConversationalOnly("谢谢！")).isTrue();
    }

    @Test
    void conversationalOnlyRejectsTaskPrompt() {
        assertThat(PlanTurnGuard.isConversationalOnly("帮我生成卫宁健康的投资分析报告")).isFalse();
    }

    @Test
    void conversationalOnlyMatchesIdentityQuestions() {
        assertThat(PlanTurnGuard.isConversationalOnly("你是谁")).isTrue();
        assertThat(PlanTurnGuard.isConversationalOnly("你能做什么？")).isTrue();
        assertThat(PlanTurnGuard.shouldNudgeForTodoWrite(
                "session-id", "plan", "你是谁", new ChatMessage(), false, 0)).isFalse();
    }

    @Test
    void shouldNudgeWhenPlanEndsWithoutTodoList() {
        ChatMessage assistant = new ChatMessage();
        assistant.setInfo(new MessageInfo());
        assertThat(PlanTurnGuard.shouldNudgeForTodoWrite(
                "session-id", "plan", "请做计划", assistant, false, 0)).isTrue();
    }

    @Test
    void shouldNotNudgeWhenTodoListCompleted() {
        ChatMessage assistant = new ChatMessage();
        assistant.setInfo(new MessageInfo());
        assistant.setParts(new ArrayList<>());
        MessagePart part = MessagePart.toolPartPending(
                "part_1", "ses_1", "msg_1", "call_1", "todo_add");
        ToolState completed = ToolState.completed(
                part.getState().getInput(),
                "{\"todos\":[]}",
                "3 todos",
                java.util.Map.of("todos", java.util.List.of()),
                part.getState().getStartTime());
        part.setState(completed);
        assistant.getParts().add(part);

        assertThat(PlanTurnGuard.hasSuccessfulTodoWrite(assistant)).isTrue();
        assertThat(PlanTurnGuard.shouldNudgeForTodoWrite(
                "session-id", "plan", "请做计划", assistant, false, 0)).isFalse();
    }

    @Test
    void shouldNotNudgeForSmallTalk() {
        ChatMessage assistant = new ChatMessage();
        assistant.setInfo(new MessageInfo());
        assertThat(PlanTurnGuard.shouldNudgeForTodoWrite(
                "session-id", "plan", "你好", assistant, false, 0)).isFalse();
    }

    @Test
    void shouldNudgeForFinalReportWhenNoTextContent() {
        ChatMessage assistant = new ChatMessage();
        assistant.setInfo(new MessageInfo());
        assistant.setParts(new ArrayList<>());
        // 无文本 part → 只有工具调用，没有可交付内容

        assertThat(PlanTurnGuard.shouldNudgeForFinalReport(assistant, 0)).isTrue();
    }

    @Test
    void shouldNotNudgeForFinalReportWhenAnyTextPresent() {
        ChatMessage assistant = new ChatMessage();
        assistant.setInfo(new MessageInfo());
        assistant.setParts(new ArrayList<>());
        MessagePart shortText = new MessagePart();
        shortText.setType(MsgPartType.TEXT);
        shortText.setText("只有一段很短的过渡语");
        assistant.getParts().add(shortText);

        // 任意文本内容 → 不催促，尊重模型判断
        assertThat(PlanTurnGuard.shouldNudgeForFinalReport(assistant, 0)).isFalse();
    }

    @Test
    void parseRequestedTodoCountFromChinesePhrase() {
        assertThat(PlanTurnGuard.parseRequestedTodoCount("帮我生成三个待办")).isEqualTo(3);
        assertThat(PlanTurnGuard.parseRequestedTodoCount("请创建 5 条待办")).isEqualTo(5);
        assertThat(PlanTurnGuard.isTodoGenerationRequest("帮我生成三个待办")).isTrue();
    }

    @Test
    void todoGenerationFallbackWritesPlaceholderTodos() {
        String userText = "帮我生成三个待办";
        assertThat(PlanTurnGuard.needsTodoGenerationFallback("session-manual-plan", userText)).isTrue();
        assertThat(PlanTurnGuard.applyTodoGenerationFallback("session-manual-plan", userText)).isTrue();
        assertThat(SessionTodo.get("session-manual-plan")).hasSize(3);
        assertThat(SessionTodo.get("session-manual-plan").get(0).getContent()).isEqualTo("待办项 1");
        assertThat(PlanTurnGuard.applyTodoGenerationFallback("session-manual-plan", userText)).isFalse();
    }

    @Test
    void todoGenerationFallbackOnlyAddsMissingItems() {
        String userText = "帮我生成三个待办";
        SessionTodo.add("session-manual-partial", java.util.List.of(todo("待办项 1", "pending")));
        assertThat(PlanTurnGuard.applyTodoGenerationFallback("session-manual-partial", userText)).isTrue();
        assertThat(SessionTodo.get("session-manual-partial")).hasSize(3);
    }

    @Test
    void shouldNotNudgeWhenTodoGenerationFallbackAlreadySatisfied() {
        ChatMessage assistant = new ChatMessage();
        assistant.setInfo(new MessageInfo());
        String userText = "帮我生成三个待办";
        assertThat(PlanTurnGuard.applyTodoGenerationFallback("session-manual-done", userText)).isTrue();
        assertThat(PlanTurnGuard.shouldNudgeForTodoWrite(
                "session-manual-done", "plan", userText, assistant, false, 0)).isFalse();
    }

    @Test
    void shouldNotNudgeForFinalReportWhenNudgeLimitReached() {
        assertThat(PlanTurnGuard.shouldNudgeForFinalReport(new ChatMessage(), 1)).isFalse();
    }
}
