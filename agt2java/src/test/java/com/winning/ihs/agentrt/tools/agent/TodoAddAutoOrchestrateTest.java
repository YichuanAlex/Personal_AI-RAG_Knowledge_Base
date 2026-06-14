package com.winning.ihs.agentrt.tools.agent;

import com.winning.ihs.agentrt.chat.orchestrate.TodoOrchestrator;
import com.winning.ihs.agentrt.core.project.StorageTestSupport;
import com.winning.ihs.agentrt.sess.content.ExecutionIntent;
import com.winning.ihs.agentrt.sess.content.SessionTodo;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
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

import com.winning.ihs.agentrt.chat.core.PromptService;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.utils.GlobalBus;

/**
 * todo_add 检测到 pending autoExecute ExecutionIntent 后自动启动编排器。
 */
class TodoAddAutoOrchestrateTest {

    @TempDir
    Path tempDir;

    private AutoCloseable storageScope;
    private TodoAddTool tool;
    private PromptService originalPromptService;
    private MessageService originalMessageService;

    @BeforeEach
    void setUp() throws Exception {
        storageScope = StorageTestSupport.isolate(tempDir);
        SessionTodo.getTodoStore().clear();
        tool = new TodoAddTool();
        originalPromptService = PromptService.INSTANCE;
        originalMessageService = MessageService.INSTANCE;
        PromptService mockPrompt = mock(PromptService.class);
        MessageService mockMessage = mock(MessageService.class);
        when(mockMessage.getMessages(anyString())).thenReturn(List.of());
        PromptService.INSTANCE = mockPrompt;
        MessageService.INSTANCE = mockMessage;
        new GlobalBus();
    }

    @AfterEach
    void tearDown() throws Exception {
        PromptService.INSTANCE = originalPromptService;
        MessageService.INSTANCE = originalMessageService;
        ContextHolder.clear();
        SessionTodo.getTodoStore().clear();
        if (storageScope != null) {
            storageScope.close();
        }
    }

    @Test
    @DisplayName("pending autoExecute intent → todo_add 后编排器 RUNNING")
    void todoAddStartsOrchestratorWhenIntentPending() throws Exception {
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
        TodoOrchestrator orchestrator = TodoOrchestrator.forSession(sid);
        assertThat(orchestrator.getState()).isEqualTo(TodoOrchestrator.State.RUNNING);
        assertThat(orchestrator.getProgress().toMap().get("runTotal")).isEqualTo(2);

        orchestrator.pause();
        verify(PromptService.INSTANCE, timeout(1000).atLeastOnce())
                .promptSyntheticUser(eq(sid), anyString(), eq("build"), isNull(), isNull());
    }
}
