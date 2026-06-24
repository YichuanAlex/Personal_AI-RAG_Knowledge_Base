package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.chat.orchest.TodoOrchestrator;
import com.winning.ihs.agentrt.base.service.SessionService;
import com.winning.ihs.agentrt.core.project.StorageTestSupport;
import com.winning.ihs.agentrt.sess.content.ExecutionIntent;
import com.winning.ihs.agentrt.sess.state.SessionStateTracker;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;

class GroupTodoGateTest {

    private static final String SID = "ses_todo_bridge_test";

    @TempDir
    Path tempDir;

    private AutoCloseable storageScope;
    private SessionService originalSessionService;

    @BeforeEach
    void setUp() {
        originalSessionService = SessionService.INSTANCE;
        SessionService mockSession = mock(SessionService.class);
        doNothing().when(mockSession).updateStatus(anyString(), anyInt());
        SessionService.INSTANCE = mockSession;
        new SessionStateTracker();
    }

    @AfterEach
    void cleanup() throws Exception {
        GroupSessionState.remove(SID);
        TodoOrchestrator.forSession(SID).reset();
        ExecutionIntent.clear(SID);
        if (storageScope != null) {
            storageScope.close();
            storageScope = null;
        }
        SessionService.INSTANCE = originalSessionService;
    }

    @Test
    void hasPendingAgentTodoAutoExecuteWhenIntentPresent() throws Exception {
        storageScope = StorageTestSupport.isolate(tempDir);
        writeAgentTodoIntent(SID);

        assertThat(GroupTodoGate.hasPendingAgentTodoAutoExecute(SID)).isTrue();
    }

    @Test
    void resumeAfterTodoMarksMemberFinishedAndClearsActiveTurn() throws Exception {
        storageScope = StorageTestSupport.isolate(tempDir);
        GroupSessionState gdc = GroupSessionState.forSession(SID);
        gdc.start("stock-team");
        gdc.markMemberDispatched("emolin", "test prompt");

        assertThat(gdc.hasActiveMemberTurn()).isTrue();
        assertThat(gdc.getControlMode()).isEqualTo(GroupSessionState.ControlMode.RelayDrive);

        GroupTodoGate.resumeAfterTodoOrchestrator(SID);

        assertThat(gdc.hasActiveMemberTurn()).isFalse();
        assertThat(gdc.getControlMode()).isEqualTo(GroupSessionState.ControlMode.HostDrive);
        assertThat(gdc.getLastFinishedMemberId()).isEqualTo("emolin");
    }

    @Test
    void resumeAfterTodoDoesNothingWhenNotDiscussPhase() throws Exception {
        storageScope = StorageTestSupport.isolate(tempDir);
        GroupSessionState gdc = GroupSessionState.forSession(SID);
        gdc.start("stock-team");
        gdc.markMemberDispatched("emolin", "test prompt");
        gdc.toExecute();

        GroupTodoGate.resumeAfterTodoOrchestrator(SID);

        assertThat(gdc.hasActiveMemberTurn()).isTrue();
        assertThat(gdc.getPhase()).isEqualTo(GroupSessionState.Phase.EXECUTE);
    }

    @Test
    void resumeAfterTodoReturnsEarlyForDirectOrchWithoutRelaySideEffects() throws Exception {
        storageScope = StorageTestSupport.isolate(tempDir);
        String sid = "ses_todo_direct_orch";
        try {
            GroupSessionState gdc = GroupSessionState.forSession(sid);
            gdc.start("stock-team");
            gdc.markMemberDispatched("emolin", "test prompt");
            assertThat(gdc.hasActiveMemberTurn()).isTrue();

            GroupOrch orch = GroupOrch.forSession(sid);
            orch.context().state = GroupOrchState.RUNNING;
            orch.context().groupId = "stock-team";
            orch.context().runQueue = java.util.List.of("emolin", "ldrone");
            orch.context().runIndex = 0;

            GroupTodoGate.resumeAfterTodoOrchestrator(sid);

            assertThat(gdc.hasActiveMemberTurn()).isTrue();
            assertThat(gdc.getLastFinishedMemberId()).isNull();
        } finally {
            GroupSessionState.remove(sid);
            GroupOrchRegistry.remove(sid);
        }
    }

    private static void writeAgentTodoIntent(String sessionId) {
        ExecutionIntent.Info intent = new ExecutionIntent.Info();
        intent.setSessionId(sessionId);
        intent.setAutoExecute(true);
        intent.setTrigger(ExecutionIntent.Trigger.AGENT_TODO);
        intent.setScope(ExecutionIntent.Scope.ALL);
        intent.setAgent("seat-emolin");
        ExecutionIntent.put(intent);
    }
}
