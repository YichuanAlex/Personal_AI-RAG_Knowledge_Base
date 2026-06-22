package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.chat.group.GroupSessionState;
import com.winning.ihs.agentrt.asset.group.GroupRegistry;
import com.winning.ihs.agentrt.core.project.Storage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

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
        GroupSessionBinder.unbind(SESSION);
        GroupSessionBinder.clearCoordinatorAutoBindOptOut(SESSION);
        try {
            Storage.remove(new String[]{"group_discussion", SESSION});
        } catch (Exception ignored) {
        }
    }

    @Test
    void ensureBoundForCoordinatorAgent_bindsStockTeamForStkhds() {
        String groupId = GroupSessionBinder.ensureBoundForCoordinatorAgent(SESSION, "stkhds");
        assertEquals("stock-team", groupId);
        assertEquals("stock-team", GroupSessionBinder.getBoundGroup(SESSION));
        GroupSessionState gdc = GroupSessionState.forSession(SESSION);
        assertEquals("stock-team", gdc.getGroupId());
    }

    @Test
    void ensureBoundForCoordinatorAgent_returnsNullForUnknownAgent() {
        assertNull(GroupSessionBinder.ensureBoundForCoordinatorAgent(SESSION, "not-a-coordinator"));
        assertNull(GroupSessionBinder.getBoundGroup(SESSION));
    }

    @Test
    void ensureBoundForCoordinatorAgent_isIdempotent() {
        GroupSessionBinder.ensureBoundForCoordinatorAgent(SESSION, "stkhds");
        assertEquals("stock-team", GroupSessionBinder.ensureBoundForCoordinatorAgent(SESSION, "stkhds"));
    }

    @Test
    void coordinatorAutoBindOptOut_blocksRebindUntilExplicitGroupStart() {
        GroupSessionBinder.markCoordinatorAutoBindOptOut(SESSION);
        assertNull(GroupSessionBinder.ensureBoundForCoordinatorAgent(SESSION, "stkhds"));
        assertNull(GroupSessionBinder.getBoundGroup(SESSION));

        GroupSessionBinder.bind(SESSION, "stock-team");
        assertEquals("stock-team", GroupSessionBinder.getBoundGroup(SESSION));
        assertEquals("stock-team", GroupSessionBinder.ensureBoundForCoordinatorAgent(SESSION, "stkhds"));
    }
}
