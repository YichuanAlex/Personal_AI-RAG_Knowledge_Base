package com.winning.ihs.agentrt.chat.service;

import com.winning.ihs.agentrt.asset.group.GroupRegistry;
import com.winning.ihs.agentrt.base.agtdto.PromptGroup;
import com.winning.ihs.agentrt.base.store.SessionGroupData;
import com.winning.ihs.agentrt.chat.group.GroupSessionBinder;
import com.winning.ihs.agentrt.chat.group.GroupSessionState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class PromptInternalExecutorApplyGroupContextTest {

    private static final String SESSION = "ses_test_apply_group_ctx";

    @BeforeEach
    void requireStockTeamInRegistry() {
        GroupRegistry.reload();
        Assumptions.assumeTrue(
                GroupRegistry.findByCoordinatorAgent("stkhds") != null,
                "dgspace groups not available in test runtime");
    }

    @AfterEach
    void cleanup() {
        GroupSessionBinder.stopGroupConsultation(SESSION);
        GroupSessionBinder.clearCoordinatorAutoBindOptOut(SESSION);
    }

    @Test
    void repeatApplyGroupContext_keepsConsultationActive() {
        GroupSessionBinder.bind(SESSION, "stock-team");
        GroupSessionState.forSession(SESSION).start("stock-team");
        assertTrue(GroupSessionBinder.isGroupConsultationActive(SESSION));

        PromptGroup group = new PromptGroup();
        group.setId("stock-team");
        group.setActive(true);
        PromptInternalExecutor.applyGroupContext(SESSION, group);

        assertTrue(GroupSessionBinder.isGroupConsultationActive(SESSION));
        SessionGroupData.GroupState state = SessionGroupData.readGroup(SESSION);
        assertTrue(state != null && state.active(), "session.data.group.active must stay true");
    }
}
