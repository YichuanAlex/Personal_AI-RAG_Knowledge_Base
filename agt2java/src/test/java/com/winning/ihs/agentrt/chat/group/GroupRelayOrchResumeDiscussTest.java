package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.asset.group.GroupRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 回归：总管收尾触发 EXECUTE 后，seat_queue 新 relay 段应能继续叫席。
 */
class GroupRelayOrchResumeDiscussTest {

    private static final String SESSION = "ses_relay_resume_discuss";

    @BeforeEach
    void setUp() {
        GroupRegistry.reload();
        Assumptions.assumeTrue(
                GroupRegistry.get("stock-team") != null,
                "stock-team group bundle required");
    }

    @AfterEach
    void cleanup() {
        GroupSessionState.remove(SESSION);
    }

    @Test
    void dispatchAfterExecuteWhenRelayQueueReplenished() {
        GroupSessionState gdc = GroupSessionState.forSession(SESSION);
        gdc.start("stock-team");
        gdc.toExecute();
        assertThat(gdc.getPhase()).isEqualTo(GroupSessionState.Phase.EXECUTE);

        gdc.replaceRelaySeats(List.of(
                new RelaySeat("emolin", "情绪", null),
                new RelaySeat("ldrone", "龙一", null)));
        assertThat(gdc.getPhase()).isEqualTo(GroupSessionState.Phase.DISCUSS);

        GroupRelayOrch.DispatchResult result =
                GroupRelayOrch.dispatchNextSeatAsync(SESSION, gdc);

        assertThat(result.dispatched()).isTrue();
        assertThat(result.memberId()).isEqualTo("emolin");
        assertThat(gdc.relayQueueSize()).isEqualTo(1);
    }
}
