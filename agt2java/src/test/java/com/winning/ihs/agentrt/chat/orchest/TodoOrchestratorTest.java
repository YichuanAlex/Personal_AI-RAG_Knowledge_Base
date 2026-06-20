package com.winning.ihs.agentrt.chat.orchest;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.utils.Bus;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.chat.service.ChatService;
import com.winning.ihs.agentrt.core.project.StorageTestSupport;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.sess.content.ExecutionIntent;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import com.winning.ihs.agentrt.sess.state.SessionStateTracker;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * TodoRunQueue + TodoOrchestrator 单元测试。
 */
class TodoOrchestratorTest {

    @TempDir
    Path tempDir;

    private AutoCloseable storageScope;
    private ChatService originalChatService;
    private MessageService originalMessageService;
    private ChatService mockChatService;
    private MessageService mockMessageService;

    @BeforeEach
    void setUp() throws Exception {
        storageScope = StorageTestSupport.isolate(tempDir);
        SessionTodo.getTodoStore().clear();
        originalChatService = ChatService.INSTANCE;
        originalMessageService = MessageService.INSTANCE;
        mockChatService = mock(ChatService.class);
        mockMessageService = mock(MessageService.class);
        ChatService.INSTANCE = mockChatService;
        MessageService.INSTANCE = mockMessageService;
        new GlobalBus();
        new SessionStateTracker();
    }

    @AfterEach
    void tearDown() throws Exception {
        ChatService.INSTANCE = originalChatService;
        MessageService.INSTANCE = originalMessageService;
        SessionTodo.getTodoStore().clear();
        if (storageScope != null) {
            storageScope.close();
        }
    }

    private static SessionTodo.Info todo(String content, String status) {
        SessionTodo.Info info = new SessionTodo.Info(content);
        info.setStatus(status);
        return info;
    }

    private static ExecutionIntent.Info intent(ExecutionIntent.Scope scope, Integer count) {
        ExecutionIntent.Info info = new ExecutionIntent.Info();
        info.setAutoExecute(true);
        info.setTrigger(ExecutionIntent.Trigger.MANUAL);
        info.setScope(scope);
        info.setCount(count);
        info.setAgent("build");
        return info;
    }

    @Nested
    @DisplayName("TodoRunQueue — 队列构建")
    class QueueTests {

        @Test
        @DisplayName("ALL scope → 全部 pending/in_progress")
        void buildAllScope() {
            List<SessionTodo.Info> todos = List.of(
                    todo("a", "pending"),
                    todo("b", "completed"),
                    todo("c", "in_progress")
            );
            List<SessionTodo.Info> queue = TodoRunQueue.build(todos, intent(ExecutionIntent.Scope.ALL, null));
            assertEquals(2, queue.size());
            assertEquals("a", queue.get(0).getContent());
            assertEquals("c", queue.get(1).getContent());
        }

        @Test
        @DisplayName("COUNT scope=1 → 只取第一条")
        void buildCountScope() {
            List<SessionTodo.Info> todos = List.of(
                    todo("a", "pending"),
                    todo("b", "pending")
            );
            List<SessionTodo.Info> queue = TodoRunQueue.build(todos, intent(ExecutionIntent.Scope.COUNT, 1));
            assertEquals(1, queue.size());
            assertEquals("a", queue.get(0).getContent());
        }

        @Test
        @DisplayName("RESUME scope → in_progress 优先")
        void buildResumeScope() {
            List<SessionTodo.Info> todos = List.of(
                    todo("a", "pending"),
                    todo("b", "in_progress"),
                    todo("c", "pending")
            );
            List<SessionTodo.Info> queue = TodoRunQueue.build(todos, intent(ExecutionIntent.Scope.RESUME, null));
            assertEquals(3, queue.size());
            assertEquals("b", queue.get(0).getContent());
        }

        @Test
        @DisplayName("IDS scope → 只选指定 id")
        void buildIdsScope() {
            SessionTodo.Info t1 = todo("a", "pending");
            SessionTodo.Info t2 = todo("b", "pending");
            SessionTodo.Info t3 = todo("c", "pending");
            ExecutionIntent.Info idsIntent = intent(ExecutionIntent.Scope.IDS, null);
            idsIntent.setTodoIds(List.of(t2.getId()));
            List<SessionTodo.Info> queue = TodoRunQueue.build(List.of(t1, t2, t3), idsIntent);
            assertEquals(1, queue.size());
            assertEquals("b", queue.get(0).getContent());
        }

        @Test
        @DisplayName("needsUserClarification 识别确认类回复")
        void clarificationHints() {
            assertTrue(TodoRunQueue.needsUserClarification("需要你确认是否继续"));
            assertTrue(TodoRunQueue.needsUserClarification("Please confirm before proceeding"));
            assertFalse(TodoRunQueue.needsUserClarification("任务已完成，结果如下"));
        }
    }

    @Nested
    @DisplayName("TodoOrchestrator — 状态机")
    class OrchestratorLifecycleTests {

        @Test
        @DisplayName("无待办 → start 返回 false")
        void startWithNoTodos() {
            String sid = "orch-empty-" + UUID.randomUUID();
            ExecutionIntent.Info intent = intent(ExecutionIntent.Scope.ALL, null);
            intent.setSessionId(sid);
            TodoOrchestrator orchestrator = TodoOrchestrator.forSession(sid);
            assertFalse(orchestrator.start(intent));
            assertEquals(TodoOrchestrator.State.IDLE, orchestrator.getState());
        }

        @Test
        @DisplayName("全部 completed → start 返回 false")
        void startWithAllCompleted() {
            String sid = "orch-done-" + UUID.randomUUID();
            SessionTodo.update(sid, List.of(todo("a", "completed")));
            ExecutionIntent.Info intent = intent(ExecutionIntent.Scope.ALL, null);
            intent.setSessionId(sid);
            TodoOrchestrator orchestrator = TodoOrchestrator.forSession(sid);
            assertFalse(orchestrator.start(intent));
        }

        @Test
        @DisplayName("编排执行线程绑定 RequestCtx sessionId")
        void executionBindsRequestContext() throws Exception {
            String sid = "orch-ctx-" + UUID.randomUUID();
            SessionTodo.update(sid, List.of(todo("step1", "pending")));
            when(mockMessageService.getMessages(sid)).thenReturn(List.of());
            when(mockMessageService.getOrCreateSessionMessages(sid)).thenReturn(new ArrayList<>());
            doAnswer(inv -> {
                assertEquals(sid, RequestCtx.currentSessionId(),
                        "orchestrator exec must bind sessionId for McpHelpGate");
                return null;
            }).when(mockChatService).promptSyntheticUser(eq(sid), anyString(), eq("build"), isNull(), isNull());

            ExecutionIntent.Info intent = intent(ExecutionIntent.Scope.ALL, null);
            intent.setSessionId(sid);
            TodoOrchestrator orchestrator = TodoOrchestrator.forSession(sid);
            assertTrue(orchestrator.start(intent));

            Thread.sleep(300);
            verify(mockChatService, atLeastOnce()).promptSyntheticUser(eq(sid), anyString(), eq("build"), isNull(), isNull());
            orchestrator.pause();
        }

        @Test
        @DisplayName("start → RUNNING，runTotal 正确")
        void startSuccess() throws Exception {
            String sid = "orch-start-" + UUID.randomUUID();
            SessionTodo.update(sid, List.of(
                    todo("step1", "pending"),
                    todo("step2", "pending")
            ));
            when(mockMessageService.getMessages(sid)).thenReturn(List.of());
            when(mockMessageService.getOrCreateSessionMessages(sid)).thenReturn(new ArrayList<>());

            ExecutionIntent.Info intent = intent(ExecutionIntent.Scope.ALL, null);
            intent.setSessionId(sid);
            TodoOrchestrator orchestrator = TodoOrchestrator.forSession(sid);

            assertTrue(orchestrator.start(intent));
            assertEquals(TodoOrchestrator.State.RUNNING, orchestrator.getState());
            assertEquals(2, orchestrator.getProgress().toMap().get("runTotal"));

            Thread.sleep(200);
            verify(mockChatService, atLeastOnce()).promptSyntheticUser(eq(sid), anyString(), eq("build"), isNull(), isNull());

            orchestrator.pause();
            assertEquals(TodoOrchestrator.State.PAUSED, orchestrator.getState());
        }

        @Test
        @DisplayName("RUNNING 时重复 start → false")
        void startWhileRunning() throws Exception {
            String sid = "orch-dup-" + UUID.randomUUID();
            SessionTodo.update(sid, List.of(todo("only", "pending")));
            when(mockMessageService.getMessages(sid)).thenReturn(List.of());
            when(mockMessageService.getOrCreateSessionMessages(sid)).thenReturn(new ArrayList<>());

            ExecutionIntent.Info intent = intent(ExecutionIntent.Scope.ALL, null);
            intent.setSessionId(sid);
            TodoOrchestrator orchestrator = TodoOrchestrator.forSession(sid);
            assertTrue(orchestrator.start(intent));
            assertFalse(orchestrator.start(intent));

            orchestrator.pause();
        }

        @Test
        @DisplayName("idle + 终态 assistant → 标 completed 并推进")
        void idleAdvancesQueue() throws Exception {
            String sid = "orch-idle-" + UUID.randomUUID();
            List<SessionTodo.Info> items = new ArrayList<>();
            SessionTodo.Info t1 = todo("first", "pending");
            SessionTodo.Info t2 = todo("second", "pending");
            items.add(t1);
            items.add(t2);
            SessionTodo.update(sid, items);

            ChatMessage userExec = buildSyntheticExecutionUserMessage(sid, 1, 2, "first");
            ChatMessage asst = buildAssistantMessage(sid, "end-turn", "第一步完成");
            List<ChatMessage> thread = new ArrayList<>(List.of(userExec, asst));

            when(mockMessageService.getMessages(sid)).thenReturn(thread);
            when(mockMessageService.getOrCreateSessionMessages(sid)).thenReturn(thread);

            ExecutionIntent.Info intent = intent(ExecutionIntent.Scope.ALL, null);
            intent.setSessionId(sid);
            TodoOrchestrator orchestrator = TodoOrchestrator.forSession(sid);
            assertTrue(orchestrator.start(intent));

            Thread.sleep(300);
            emitSessionIdle(sid);
            Thread.sleep(500);

            List<SessionTodo.Info> after = SessionTodo.get(sid);
            assertEquals("completed", after.get(0).getStatus());
            assertEquals("in_progress", after.get(1).getStatus());

            orchestrator.pause();
        }

        @Test
        @DisplayName("会话 busy 时不因 idle 超时误暂停")
        void busySessionDoesNotIdleTimeout() throws Exception {
            String sid = "orch-busy-" + UUID.randomUUID();
            SessionTodo.update(sid, List.of(todo("first", "pending"), todo("second", "pending")));
            when(mockMessageService.getMessages(sid)).thenReturn(List.of());
            when(mockMessageService.getOrCreateSessionMessages(sid)).thenReturn(new ArrayList<>());

            ExecutionIntent.Info intent = intent(ExecutionIntent.Scope.ALL, null);
            intent.setSessionId(sid);
            TodoOrchestrator orchestrator = TodoOrchestrator.forSession(sid);
            assertTrue(orchestrator.start(intent));

            SessionStateTracker.INSTANCE.start(sid);
            for (int i = 0; i < 50; i++) {
                emitPromptComplete(sid);
            }
            Thread.sleep(600);

            assertEquals(TodoOrchestrator.State.RUNNING, orchestrator.getState());
            SessionStateTracker.INSTANCE.finish(sid);
            orchestrator.pause();
        }

        @Test
        @DisplayName("pause 后 resume 从 in_progress 续跑")
        void resumeResetsRunIndex() throws Exception {
            String sid = "orch-resume-" + UUID.randomUUID();
            List<SessionTodo.Info> items = new ArrayList<>();
            SessionTodo.Info t1 = todo("first", "pending");
            SessionTodo.Info t2 = todo("second", "pending");
            SessionTodo.Info t3 = todo("third", "pending");
            items.add(t1);
            items.add(t2);
            items.add(t3);
            SessionTodo.update(sid, items);

            when(mockMessageService.getMessages(sid)).thenReturn(List.of());
            when(mockMessageService.getOrCreateSessionMessages(sid)).thenReturn(new ArrayList<>());

            ExecutionIntent.Info intent = intent(ExecutionIntent.Scope.ALL, null);
            intent.setSessionId(sid);
            TodoOrchestrator orchestrator = TodoOrchestrator.forSession(sid);
            assertTrue(orchestrator.start(intent));

            Thread.sleep(200);
            SessionTodo.updateStatusById(sid, t1.getId(), "completed");
            SessionTodo.updateStatusById(sid, t2.getId(), "in_progress");
            orchestrator.pause();

            assertTrue(orchestrator.resume());
            assertEquals(TodoOrchestrator.State.RUNNING, orchestrator.getState());
            // 全量口径：第1条已完成，正在执行第2条「second」→ runStep=2（与会话整体进度一致，
            // 不再因 resume rebuild 而跳回 1）。
            assertEquals(2, orchestrator.getProgress().toMap().get("runStep"));
            assertEquals(3, orchestrator.getProgress().toMap().get("runTotal"));

            Thread.sleep(200);
            verify(mockChatService, atLeastOnce()).promptSyntheticUser(eq(sid), contains("second"), eq("build"), isNull(), isNull());

            orchestrator.pause();
        }

        @Test
        @DisplayName("IDLE + 未完成待办 → resume 自动续跑")
        void resumeRecoversFromIdle() throws Exception {
            String sid = "orch-idle-recover-" + UUID.randomUUID();
            List<SessionTodo.Info> items = new ArrayList<>();
            SessionTodo.Info t1 = todo("first", "completed");
            SessionTodo.Info t2 = todo("second", "in_progress");
            SessionTodo.Info t3 = todo("third", "pending");
            items.add(t1);
            items.add(t2);
            items.add(t3);
            SessionTodo.update(sid, items);

            when(mockMessageService.getMessages(sid)).thenReturn(List.of());
            when(mockMessageService.getOrCreateSessionMessages(sid)).thenReturn(new ArrayList<>());

            TodoOrchestrator orchestrator = TodoOrchestrator.forSession(sid);
            assertTrue(orchestrator.resume());
            assertEquals(TodoOrchestrator.State.RUNNING, orchestrator.getState());

            Thread.sleep(200);
            verify(mockChatService, atLeastOnce()).promptSyntheticUser(eq(sid), contains("second"), eq("build"), isNull(), isNull());

            orchestrator.pause();
        }

        @Test
        @DisplayName("assistant 需用户确认 → PAUSED")
        void idlePausesOnClarification() throws Exception {
            String sid = "orch-clarify-" + UUID.randomUUID();
            SessionTodo.update(sid, List.of(todo("task", "pending")));
            ChatMessage userExec = buildSyntheticExecutionUserMessage(sid, 1, 1, "task");
            ChatMessage asst = buildAssistantMessage(sid, "end-turn", "需要你确认是否删除文件");
            List<ChatMessage> thread = new ArrayList<>(List.of(userExec, asst));
            when(mockMessageService.getMessages(sid)).thenReturn(thread);
            when(mockMessageService.getOrCreateSessionMessages(sid)).thenReturn(thread);

            ExecutionIntent.Info intent = intent(ExecutionIntent.Scope.ALL, null);
            intent.setSessionId(sid);
            TodoOrchestrator orchestrator = TodoOrchestrator.forSession(sid);
            assertTrue(orchestrator.start(intent));

            Thread.sleep(200);
            emitSessionIdle(sid);
            Thread.sleep(400);

            assertEquals(TodoOrchestrator.State.PAUSED, orchestrator.getState());
            assertTrue(String.valueOf(orchestrator.getProgress().toMap().get("reason")).contains("clarification_needed"));
        }
    }

    private static ChatMessage buildSyntheticExecutionUserMessage(String sessionId, int step, int total, String content) {
        String prompt = "你现在只执行第 " + step + "/" + total + " 条待办。\n当前待办：" + content;
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.USER)
                .id("msg_user_" + UUID.randomUUID())
                .sessionId(sessionId)
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis())
                .build();
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.TEXT)
                .id("part_" + UUID.randomUUID())
                .text(prompt)
                .synthetic(true)
                .build();
        return new ChatMessage(info, List.of(part));
    }

    private static ChatMessage buildAssistantMessage(String sessionId, String finish, String text) {
        MessageInfo info = MessageInfo.infoBuilder()
                .type(MessageInfo.MessageType.ASSISTANT)
                .id("msg_asst_" + UUID.randomUUID())
                .sessionId(sessionId)
                .finish(finish)
                .createdAt(System.currentTimeMillis())
                .updatedAt(System.currentTimeMillis())
                .build();
        MessagePart part = MessagePart.builder()
                .type(MsgPartType.TEXT)
                .id("part_" + UUID.randomUUID())
                .text(text)
                .build();
        return new ChatMessage(info, List.of(part));
    }

    private static void emitSessionIdle(String sessionId) {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("sessionID", sessionId);
        props.put("status", Map.of("type", "idle"));
        Bus.EventPayload payload = new Bus.EventPayload("session.status", props);
        GlobalBus.emit("session.status", new Bus.GlobalBusEventPayload(null, payload));
    }

    private static void emitPromptComplete(String sessionId) {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("sessionID", sessionId);
        Bus.EventPayload payload = new Bus.EventPayload("prompt.complete", props);
        GlobalBus.emit("prompt.complete", new Bus.GlobalBusEventPayload(null, payload));
    }
}
