package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.asset.group.GroupInfo;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.chat.hoster.GroupDiscussionController;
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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GroupOrchTest {

    @TempDir
    Path tempDir;

    private AutoCloseable storageScope;
    private MessageService originalMessageService;

    @BeforeEach
    void setUp() throws Exception {
        storageScope = StorageTestSupport.isolate(tempDir);
        originalMessageService = MessageService.INSTANCE;
        MessageService mockMessage = mock(MessageService.class);
        when(mockMessage.getOrCreateSessionMessages(anyString())).thenReturn(new ArrayList<>());
        MessageService.INSTANCE = mockMessage;
        new GlobalBus();
        new SessionStateTracker();
    }

    @AfterEach
    void tearDown() throws Exception {
        MessageService.INSTANCE = originalMessageService;
        GroupDiscussionController.remove("ses_orch_test");
        GroupOrchRegistry.remove("ses_orch_test");
        GroupOrchPersistence.clear("ses_orch_test");
        if (storageScope != null) {
            storageScope.close();
        }
    }

    @Test
    void startRejectsWhenHostRelayBusy() {
        GroupInfo group = sampleGroup();
        GroupDiscussionController gdc = GroupDiscussionController.forSession("ses_orch_test");
        gdc.start("stock-team");
        gdc.replaceRelayQueue(java.util.List.of("emolin"));

        GroupUserRoutingDecision decision = new GroupUserRoutingDecision(
                GroupRouting.Mode.direct, UtteranceKind.DIRECT_QA,
                java.util.List.of("emolin"), "stkhds", true);

        assertThatThrownBy(() -> GroupOrch.start(
                "ses_orch_test", "你好", group, gdc, decision, GroupRouting.empty(), "model"))
                .isInstanceOf(GroupOrch.GroupOrchStartException.class);
        assertThat(GroupOrch.forSession("ses_orch_test").getState()).isEqualTo(GroupOrchState.IDLE);
    }

    @Test
    void persistenceRoundTrip() {
        GroupOrch orch = GroupOrch.forSession("ses_orch_test");
        assertThat(orch.getState()).isEqualTo(GroupOrchState.IDLE);

        GroupOrchContext internal = new GroupOrchContext("ses_orch_test");
        internal.state = GroupOrchState.RUNNING;
        internal.groupId = "stock-team";
        internal.runQueue = java.util.List.of("emolin", "ldrone");
        internal.runIndex = 1;
        internal.userTopic = "今天主线";
        internal.utteranceKind = UtteranceKind.DIRECT_TASK;
        GroupOrchPersistence.persist(internal);

        GroupOrchContext restored = new GroupOrchContext("ses_orch_test");
        GroupOrchPersistence.restoreIfPresent(restored);

        assertThat(restored.state).isEqualTo(GroupOrchState.RUNNING);
        assertThat(restored.runQueue).containsExactly("emolin", "ldrone");
        assertThat(restored.runIndex).isEqualTo(1);
        assertThat(restored.userTopic).isEqualTo("今天主线");
        assertThat(restored.utteranceKind).isEqualTo(UtteranceKind.DIRECT_TASK);
    }

    @Test
    void isRunningFalseWhenIdle() {
        assertThat(GroupOrch.isRunning("ses_orch_test")).isFalse();
    }

    @Test
    void abortRunningClearsRunningState() {
        GroupOrchContext internal = new GroupOrchContext("ses_orch_test");
        internal.state = GroupOrchState.RUNNING;
        internal.groupId = "stock-team";
        internal.runQueue = java.util.List.of("emolin");
        internal.runIndex = 0;
        GroupOrchPersistence.persist(internal);

        GroupOrch.abortRunning("ses_orch_test", "test_abort");
        assertThat(GroupOrch.isRunning("ses_orch_test")).isFalse();
        assertThat(GroupOrch.forSession("ses_orch_test").getState()).isEqualTo(GroupOrchState.FAILED);
    }

    @Test
    void supersedeStaleRunningAllowsNewStart() {
        GroupOrchContext internal = new GroupOrchContext("ses_orch_test");
        internal.state = GroupOrchState.RUNNING;
        internal.groupId = "stock-team";
        internal.runQueue = java.util.List.of("emolin");
        internal.runIndex = 0;
        internal.userTopic = "旧 @ 请求";
        internal.utteranceKind = UtteranceKind.DIRECT_TASK;
        GroupOrchPersistence.persist(internal);

        GroupInfo group = sampleGroup();
        GroupDiscussionController gdc = GroupDiscussionController.forSession("ses_orch_test");
        GroupUserRoutingDecision decision = new GroupUserRoutingDecision(
                GroupRouting.Mode.direct, UtteranceKind.DIRECT_TASK,
                java.util.List.of("emolin"), "stkhds", true);

        var userMsg = GroupOrch.start(
                "ses_orch_test", "新 @ 请求", group, gdc, decision, GroupRouting.empty(), "glm-5.1");

        assertThat(userMsg).isNotNull();
        assertThat(userMsg.getInfo().getSessionId()).isEqualTo("ses_orch_test");
    }

    @Test
    void failedStateResetOnNewStart() {
        GroupOrchContext internal = new GroupOrchContext("ses_orch_test");
        internal.state = GroupOrchState.FAILED;
        internal.groupId = "stock-team";
        internal.runQueue = java.util.List.of("emolin");
        internal.runIndex = 0;
        internal.reason = "idle_timeout: seat turn not terminal";
        GroupOrchPersistence.persist(internal);

        GroupInfo group = sampleGroup();
        GroupDiscussionController gdc = GroupDiscussionController.forSession("ses_orch_test");
        GroupUserRoutingDecision decision = new GroupUserRoutingDecision(
                GroupRouting.Mode.direct, UtteranceKind.DIRECT_QA,
                java.util.List.of("emolin"), "stkhds", true);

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
