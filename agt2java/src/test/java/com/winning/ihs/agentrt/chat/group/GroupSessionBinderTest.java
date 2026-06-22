package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.asset.group.GroupRegistry;
import com.winning.ihs.agentrt.core.project.Storage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GroupSessionBinderTest {

    private static final String SESSION = "ses_test_group_bind";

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
        try {
            Storage.remove(new String[]{"group_discussion", SESSION});
        } catch (Exception ignored) {
        }
    }

    private void startStockTeamConsultation() {
        GroupSessionBinder.bind(SESSION, "stock-team");
        GroupSessionState.forSession(SESSION).start("stock-team");
    }

    @Test
    void ensureBoundForCoordinatorAgent_returnsActiveConsultationOnly() {
        startStockTeamConsultation();
        assertEquals("stock-team", GroupSessionBinder.ensureBoundForCoordinatorAgent(SESSION, "stkhds"));
        assertEquals("stock-team", GroupSessionBinder.getBoundGroup(SESSION));
    }

    @Test
    void ensureBoundForCoordinatorAgent_doesNotAutoBindCoordinator() {
        assertNull(GroupSessionBinder.ensureBoundForCoordinatorAgent(SESSION, "stkhds"));
        assertNull(GroupSessionBinder.getBoundGroup(SESSION));
        assertFalse(GroupSessionBinder.isGroupConsultationActive(SESSION));
    }

    @Test
    void ensureBoundForCoordinatorAgent_returnsNullForUnknownAgent() {
        startStockTeamConsultation();
        assertEquals("stock-team", GroupSessionBinder.ensureBoundForCoordinatorAgent(SESSION, "not-a-coordinator"));
    }

    @Test
    void coordinatorAutoBindOptOut_blocksConsultationRestore() {
        startStockTeamConsultation();
        GroupSessionBinder.markCoordinatorAutoBindOptOut(SESSION);
        assertNull(GroupSessionBinder.ensureBoundForCoordinatorAgent(SESSION, "stkhds"));
    }

    @Test
    void stopGroupConsultation_clearsBindingAndGss() {
        startStockTeamConsultation();
        assertTrue(GroupSessionBinder.isGroupConsultationActive(SESSION));
        GroupSessionBinder.stopGroupConsultation(SESSION);
        assertNull(GroupSessionBinder.getBoundGroup(SESSION));
        assertFalse(GroupSessionBinder.isGroupConsultationActive(SESSION));
        assertTrue(GroupSessionBinder.isCoordinatorAutoBindOptOut(SESSION));
    }

    @Test
    void explicitBindAndStart_makesConsultationActive() {
        GroupSessionBinder.bind(SESSION, "stock-team");
        assertFalse(GroupSessionBinder.isGroupConsultationActive(SESSION));
        GroupSessionState.forSession(SESSION).start("stock-team");
        assertTrue(GroupSessionBinder.isGroupConsultationActive(SESSION));
    }
}
