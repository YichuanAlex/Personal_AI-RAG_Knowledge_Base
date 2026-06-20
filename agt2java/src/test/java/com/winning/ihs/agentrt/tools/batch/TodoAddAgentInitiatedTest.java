package com.winning.ihs.agentrt.tools.batch;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.chat.orchest.TodoOrchestrator;
import com.winning.ihs.agentrt.chat.service.ChatService;
import com.winning.ihs.agentrt.core.project.StorageTestSupport;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.sess.content.ExecutionIntent;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import com.winning.ihs.agentrt.tools.todo.TodoAddTool;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 助手自发 todo_add（用户未要求创建待办）→ 待办落库 + 写 AGENT_TODO 自动执行意图。
 */
class TodoAddAgentInitiatedTest {

    private static final String SID = "test-agent-initiated";

    @TempDir
    Path tempDir;

    private AutoCloseable storageScope;
    private TodoAddTool tool;
    private MessageService originalMessageService;
    private ChatService originalChatService;

    @BeforeEach
    void setUp() throws Exception {
        storageScope = StorageTestSupport.isolate(tempDir);
        SessionTodo.getTodoStore().clear();
        tool = new TodoAddTool();
        originalMessageService = MessageService.INSTANCE;
        originalChatService = ChatService.INSTANCE;
        MessageService.INSTANCE = mock(MessageService.class);
        ChatService.INSTANCE = mock(ChatService.class);
        ContextHolder.setSessionID(SID);
        ContextHolder.setAgentName("npcx");
    }

    @AfterEach
    void tearDown() throws Exception {
        MessageService.INSTANCE = originalMessageService;
        ChatService.INSTANCE = originalChatService;
        TodoOrchestrator.forSession(SID).reset();
        ExecutionIntent.clear(SID);
        ContextHolder.clear();
        SessionTodo.getTodoStore().clear();
        if (storageScope != null) {
            storageScope.close();
        }
    }

    @Test
    @DisplayName("助手自发 todo_add → 待办落库 + AGENT_TODO autoExecute 意图")
    void agentInitiatedWritesTodosAndAutoExecuteIntent() {
        stubUserMessage("主线预测");

        Map<String, Object> result = tool.todoAdd(List.of(
                Map.of("content", "步骤1", "priority", "high"),
                Map.of("content", "步骤2", "priority", "medium")
        ));

        assertThat(result).doesNotContainKey("error");
        assertThat(result).doesNotContainKey("__suspend");
        assertThat(SessionTodo.get(SID)).hasSize(2);

        ExecutionIntent.Info intent = ExecutionIntent.getUnconsumedAutoIntent(SID);
        assertThat(intent).isNotNull();
        assertThat(intent.isAutoExecute()).isTrue();
        assertThat(intent.getTrigger()).isEqualTo(ExecutionIntent.Trigger.AGENT_TODO);
        assertThat(intent.getAgent()).isEqualTo("npcx");
    }

    @Test
    @DisplayName("用户明确要求创建待办 → 落库但不写 AGENT_TODO 意图")
    void userExplicitDoesNotWriteAgentTodoIntent() {
        stubUserMessage("帮我生成三个待办");

        Map<String, Object> result = tool.todoAdd(List.of(
                Map.of("content", "待办项 1", "priority", "medium")
        ));

        assertThat(result).doesNotContainKey("error");
        assertThat(SessionTodo.get(SID)).hasSize(1);
        assertThat(ExecutionIntent.getUnconsumedAutoIntent(SID)).isNull();
    }

    private void stubUserMessage(String text) {
        ChatMessage user = ChatMessage.builder()
                .info(MessageInfo.infoBuilder()
                        .id("msg_user")
                        .type(ChatMsgType.USER)
                        .sessionId(SID)
                        .build())
                .parts(List.of(MessagePart.builder()
                        .type(MsgPartType.TEXT)
                        .text(text)
                        .build()))
                .build();
        when(MessageService.INSTANCE.getMessages(anyString())).thenReturn(List.of(user));
    }
}
