package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.asset.group.GroupInfo;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.service.SessionService;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.chat.group.GroupSessionState;
import com.winning.ihs.agentrt.core.project.StorageTestSupport;
import com.winning.ihs.agentrt.sess.state.SessionStateTracker;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doNothing;

class GroupOrchTest {

    @TempDir
    Path tempDir;

    private AutoCloseable storageScope;
    private MessageService originalMessageService;
    private SessionService originalSessionService;

    @BeforeEach
    void setUp() throws Exception {
        storageScope = StorageTestSupport.isolate(tempDir);
        originalMessageService = MessageService.INSTANCE;
        originalSessionService = SessionService.INSTANCE;
        MessageService mockMessage = mock(MessageService.class);
        when(mockMessage.getOrCreateSessionMessages(anyString())).thenReturn(new ArrayList<>());
        MessageService.INSTANCE = mockMessage;
        SessionService mockSession = mock(SessionService.class);
        doNothing().when(mockSession).updateStatus(anyString(), anyInt());
        SessionService.INSTANCE = mockSession;
        new GlobalBus();
        new SessionStateTracker();
    }

    @AfterEach
    void tearDown() throws Exception {
        MessageService.INSTANCE = originalMessageService;
        SessionService.INSTANCE = originalSessionService;
        GroupSessionState.remove("ses_orch_test");
        GroupOrchRegistry.remove("ses_orch_test");
        if (storageScope != null) {
            storageScope.close();
        }
    }

    @Test
    void startRejectsWhenHostRelayBusy() {
        GroupInfo group = sampleGroup();
        GroupSessionState gdc = GroupSessionState.forSession("ses_orch_test");
        gdc.start("stock-team");
        gdc.replaceRelayQueue(java.util.List.of("emolin"));

        GroupRouteDecision decision = new GroupRouteDecision(
                GroupRouting.Mode.direct, UtteranceKind.DIRECT_QA,
                java.util.List.of("emolin"), "stkhds", true);

        assertThatThrownBy(() -> GroupOrch.start(
                "ses_orch_test", "你好", group, gdc, decision, GroupRouting.empty(), "model"))
                .isInstanceOf(GroupOrch.GroupOrchStartException.class);
        assertThat(GroupOrch.forSession("ses_orch_test").getState()).isEqualTo(GroupOrchState.IDLE);
    }

    @Test
    void isRunningFalseWhenIdle() {
        assertThat(GroupOrch.isRunning("ses_orch_test")).isFalse();
    }

    @Test
    void abortRunningClearsRunningState() {
        GroupInfo group = sampleGroup();
        GroupSessionState gdc = GroupSessionState.forSession("ses_orch_test");
        GroupRouteDecision decision = new GroupRouteDecision(
                GroupRouting.Mode.direct, UtteranceKind.DIRECT_QA,
                java.util.List.of("emolin"), "stkhds", true);
        GroupOrch.start("ses_orch_test", "测试中止", group, gdc, decision, GroupRouting.empty(), "glm-5.1");

        GroupOrch.abortRunning("ses_orch_test", "test_abort");
        assertThat(GroupOrch.isRunning("ses_orch_test")).isFalse();
        assertThat(GroupOrch.forSession("ses_orch_test").getState()).isNotEqualTo(GroupOrchState.RUNNING);
    }

    @Test
    void supersedeStaleRunningAllowsNewStart() {
        GroupInfo group = sampleGroup();
        GroupSessionState gdc = GroupSessionState.forSession("ses_orch_test");
        GroupRouteDecision decision = new GroupRouteDecision(
                GroupRouting.Mode.direct, UtteranceKind.DIRECT_TASK,
                java.util.List.of("emolin"), "stkhds", true);

        GroupOrch.start("ses_orch_test", "旧 @ 请求", group, gdc, decision, GroupRouting.empty(), "glm-5.1");
        GroupOrch.abortRunning("ses_orch_test", "superseded_by_new_direct");
        var userMsg = GroupOrch.start(
                "ses_orch_test", "新 @ 请求", group, gdc, decision, GroupRouting.empty(), "glm-5.1");

        assertThat(userMsg).isNotNull();
        assertThat(userMsg.getInfo().getSessionId()).isEqualTo("ses_orch_test");
    }

    @Test
    void failedStateResetOnNewStart() {
        GroupInfo group = sampleGroup();
        GroupSessionState gdc = GroupSessionState.forSession("ses_orch_test");
        GroupRouteDecision decision = new GroupRouteDecision(
                GroupRouting.Mode.direct, UtteranceKind.DIRECT_QA,
                java.util.List.of("emolin"), "stkhds", true);

        GroupOrch.start("ses_orch_test", "首次启动", group, gdc, decision, GroupRouting.empty(), "glm-5.1");
        GroupOrch.abortRunning("ses_orch_test", "failed_then_restart");
        var userMsg = GroupOrch.start(
                "ses_orch_test", "重试 @", group, gdc, decision, GroupRouting.empty(), "glm-5.1");

        assertThat(userMsg).isNotNull();
    }

    private static GroupInfo sampleGroup() {
        GroupInfo g = new GroupInfo();
        g.setId("stock-team");
        g.setCoordinatorAgent("stkhds");
        com.winning.ihs.agentrt.asset.group.GroupMember emolin =
                new com.winning.ihs.agentrt.asset.group.GroupMember();
        emolin.setId("emolin");
        emolin.setDisplayName("情绪主线席");
        g.setMembers(java.util.List.of(emolin));
        return g;
    }
}
