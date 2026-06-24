package com.winning.ihs.agentrt.tools.batch;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.chat.orchest.OrchestratorAutoStart;
import com.winning.ihs.agentrt.chat.orchest.TodoOrchestrator;
import com.winning.ihs.agentrt.chat.orchest.TodoOrchState;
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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * 用户显式创建待办 + autoExecute intent → todo_add 后由 OrchestratorAutoStart 启动。
 */
class TodoAddAutoOrchestrateTest {

    @TempDir
    Path tempDir;

    private AutoCloseable storageScope;
    private TodoAddTool tool;
    private ChatService originalChatService;
    private MessageService originalMessageService;

    @BeforeEach
    void setUp() throws Exception {
        storageScope = StorageTestSupport.isolate(tempDir);
        SessionTodo.getTodoStore().clear();
        tool = new TodoAddTool();
        originalChatService = ChatService.INSTANCE;
        originalMessageService = MessageService.INSTANCE;
        ChatService mockPrompt = mock(ChatService.class);
        MessageService mockMessage = mock(MessageService.class);
        ChatMessage user = ChatMessage.builder()
                .info(MessageInfo.infoBuilder()
                        .id("msg_user")
                        .type(ChatMsgType.USER)
                        .sessionId("sid")
                        .build())
                .parts(List.of(MessagePart.builder()
                        .type(MsgPartType.TEXT)
                        .text("创建待办并自动执行")
                        .build()))
                .build();
        when(mockMessage.getMessages(anyString())).thenReturn(List.of(user));
        ChatService.INSTANCE = mockPrompt;
        MessageService.INSTANCE = mockMessage;
        new com.winning.ihs.agentrt.base.utils.GlobalBus();
    }

    @AfterEach
    void tearDown() throws Exception {
        ChatService.INSTANCE = originalChatService;
        MessageService.INSTANCE = originalMessageService;
        ContextHolder.clear();
        SessionTodo.getTodoStore().clear();
        if (storageScope != null) {
            storageScope.close();
        }
    }

    @Test
    @DisplayName("用户显式创建 + autoExecute intent → OrchestratorAutoStart 启动 RUNNING")
    void orchestratorStartsAfterTodoAddAndAutoStart() throws Exception {
        String sid = "auto-orch-" + UUID.randomUUID();
        ContextHolder.setSessionID(sid);
        ContextHolder.setAgentName("build");

        ExecutionIntent.Info intent = new ExecutionIntent.Info();
        intent.setSessionId(sid);
        intent.setAutoExecute(true);
        intent.setTrigger(ExecutionIntent.Trigger.NL_AUTO);
        intent.setScope(ExecutionIntent.Scope.ALL);
        intent.setAgent("build");
        ExecutionIntent.put(intent);

        Map<String, Object> result = tool.todoAdd(List.of(
                Map.of("content", "第一步", "priority", "high"),
                Map.of("content", "第二步", "priority", "medium")
        ));

        assertThat(result).doesNotContainKey("error");
        assertThat(result).doesNotContainKey("__suspend");

        OrchestratorAutoStart.tryAutoStart(sid);

        TodoOrchestrator orchestrator = TodoOrchestrator.forSession(sid);
        assertThat(orchestrator.getState()).isEqualTo(TodoOrchState.RUNNING);
        assertThat(orchestrator.getProgress().toMap().get("runTotal")).isEqualTo(2);

        orchestrator.pause();
        verify(ChatService.INSTANCE, timeout(1000).atLeastOnce())
                .promptSyntheticUser(eq(sid), anyString(), eq("build"), isNull(), isNull());
    }
}
