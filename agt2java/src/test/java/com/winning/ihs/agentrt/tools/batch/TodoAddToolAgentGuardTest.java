package com.winning.ihs.agentrt.tools.batch;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.chat.orchest.TodoOrchestrator;
import com.winning.ihs.agentrt.chat.orchest.TodoOrchState;
import com.winning.ihs.agentrt.chat.service.ChatService;
import com.winning.ihs.agentrt.core.project.StorageTestSupport;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import com.winning.ihs.agentrt.tools.todo.TodoAddTool;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.lang.reflect.Field;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TodoAddToolAgentGuardTest {

    private TodoAddTool tool;
    private MessageService originalMessageService;
    private ChatService originalChatService;

    @TempDir
    Path tempDir;

    private AutoCloseable storageScope;

    @BeforeEach
    void setUp() throws Exception {
        storageScope = StorageTestSupport.isolate(tempDir);
        SessionTodo.getTodoStore().clear();
        tool = new TodoAddTool();
        originalMessageService = MessageService.INSTANCE;
        originalChatService = ChatService.INSTANCE;
        MessageService.INSTANCE = mock(MessageService.class);
        ChatService.INSTANCE = mock(ChatService.class);
        stubUserMessage("添加待办");
        ContextHolder.setSessionID("test-session-todo-guard");
    }

    @AfterEach
    void tearDown() throws Exception {
        MessageService.INSTANCE = originalMessageService;
        ChatService.INSTANCE = originalChatService;
        SessionTodo.getTodoStore().clear();
        String sessionId = ContextHolder.getSessionID();
        if (sessionId != null) {
            TodoOrchestrator.forSession(sessionId).reset();
        }
        ContextHolder.clear();
        if (storageScope != null) {
            storageScope.close();
        }
    }

    private void stubUserMessage(String text) {
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.TEXT)
                .text(text)
                .build();
        ChatMessage user = ChatMessage.builder()
                .info(MessageInfo.infoBuilder()
                        .id("msg_user")
                        .type(ChatMsgType.USER)
                        .sessionId("test-session-todo-guard")
                        .build())
                .parts(List.of(part))
                .build();
        when(MessageService.INSTANCE.getMessages(anyString())).thenReturn(List.of(user));
    }

    @Test
    void buildAgentTodoAddUsesSkillSource() {
        ContextHolder.setAgentName("build");
        Map<String, Object> result = tool.todoAdd(List.of(Map.of("content", "task", "priority", "low")));
        assertThat(result).doesNotContainKey("error");
        assertThat(result).containsKey("output");
        @SuppressWarnings("unchecked")
        List<SessionTodo.Info> todos = (List<SessionTodo.Info>)
                ((Map<String, Object>) result.get("metadata")).get("todos");
        assertThat(todos.get(0).getSource()).isEqualTo("skill");
    }

    @Test
    void planAgentMayTodoAdd() {
        ContextHolder.setAgentName("plan");
        Map<String, Object> result = tool.todoAdd(List.of(Map.of("content", "task", "priority", "low")));
        assertThat(result).doesNotContainKey("error");
        assertThat(result).containsKey("output");
    }

    @Test
    void todoAddSkipsDuplicateContent() {
        ContextHolder.setAgentName("build");
        Map<String, Object> first = tool.todoAdd(List.of(
                Map.of("content", "Ok1", "priority", "low"),
                Map.of("content", "Ok2", "priority", "low")));
        assertThat(first).doesNotContainKey("error");
        assertThat(SessionTodo.get(ContextHolder.getSessionID())).hasSize(2);

        Map<String, Object> second = tool.todoAdd(List.of(
                Map.of("content", "Ok1", "priority", "low"),
                Map.of("content", "Ok2", "priority", "low"),
                Map.of("content", "Ok3", "priority", "low")));
        assertThat(second).doesNotContainKey("error");
        assertThat(SessionTodo.get(ContextHolder.getSessionID())).hasSize(3);
    }

    @Test
    void todoAddRejectedWhileOrchestratorRunning() throws Exception {
        String sessionId = ContextHolder.getSessionID();
        TodoOrchestrator orchestrator = TodoOrchestrator.forSession(sessionId);
        Field ctxField = TodoOrchestrator.class.getDeclaredField("ctx");
        ctxField.setAccessible(true);
        Object ctx = ctxField.get(orchestrator);
        Field stateField = ctx.getClass().getDeclaredField("state");
        stateField.setAccessible(true);
        stateField.set(ctx, TodoOrchState.RUNNING);
        Map<String, Object> result = tool.todoAdd(List.of(Map.of("content", "duplicate", "priority", "low")));
        assertThat(result).containsEntry("error", "编排器执行中禁止 todo_add，请通过当前步骤完成待办推进。");
    }
}
