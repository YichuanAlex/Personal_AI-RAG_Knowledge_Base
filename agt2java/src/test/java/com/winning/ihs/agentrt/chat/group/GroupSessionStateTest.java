package com.winning.ihs.agentrt.chat.group;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GroupSessionStateTest {

    @AfterEach
    void cleanup() {
        GroupSessionState.remove("ses_test_gdc");
    }

    @Test
    void relayQueueSetAndPopWithHints() {
        GroupSessionState gdc = GroupSessionState.forSession("ses_test_gdc");
        gdc.start("stock-team");
        assertThat(gdc.getControlMode()).isEqualTo(GroupSessionState.ControlMode.HostDrive);

        gdc.replaceRelaySeats(List.of(
                new RelaySeat("emolin", "定调", null),
                new RelaySeat("ldrone", "龙一接力", null)));
        assertThat(gdc.getControlMode()).isEqualTo(GroupSessionState.ControlMode.RelayDrive);
        assertThat(gdc.peekRelaySeat().memberId()).isEqualTo("emolin");
        assertThat(gdc.peekRelaySeat().hint()).isEqualTo("定调");

        RelaySeat first = gdc.popRelaySeat();
        assertThat(first.memberId()).isEqualTo("emolin");
        assertThat(gdc.peekRelayQueue()).isEqualTo("ldrone");

        gdc.clearRelayQueue();
        assertThat(gdc.getControlMode()).isEqualTo(GroupSessionState.ControlMode.HostDrive);
    }

    @Test
    void awaitingUserBlocksOrchestrationState() {
        GroupSessionState gdc = GroupSessionState.forSession("ses_test_gdc");
        gdc.start("stock-team");
        gdc.setAwaitingUser(true);
        assertThat(gdc.isAwaitingUser()).isTrue();
        gdc.replaceRelaySeats(List.of(new RelaySeat("emolin")));
        assertThat(gdc.isAwaitingUser()).isFalse();
    }

    @Test
    void replaceRelaySeatsResumesDiscussAfterExecute() {
        GroupSessionState gdc = GroupSessionState.forSession("ses_test_gdc");
        gdc.start("stock-team");
        assertThat(gdc.getRound()).isEqualTo(1);

        gdc.toExecute();
        assertThat(gdc.getPhase()).isEqualTo(GroupSessionState.Phase.EXECUTE);
        assertThat(gdc.relayQueueSize()).isZero();

        gdc.replaceRelaySeats(List.of(
                new RelaySeat("riskct", "估值", null),
                new RelaySeat("ldrone", "龙一", null)));

        assertThat(gdc.getPhase()).isEqualTo(GroupSessionState.Phase.DISCUSS);
        assertThat(gdc.getRound()).isEqualTo(2);
        assertThat(gdc.relayQueueSize()).isEqualTo(2);
        assertThat(gdc.getControlMode()).isEqualTo(GroupSessionState.ControlMode.RelayDrive);
    }

    @Test
    void appendRelaySeatsResumesDiscussAfterExecute() {
        GroupSessionState gdc = GroupSessionState.forSession("ses_test_gdc");
        gdc.start("stock-team");
        gdc.toExecute();

        gdc.appendRelaySeats(List.of(new RelaySeat("emolin")));

        assertThat(gdc.getPhase()).isEqualTo(GroupSessionState.Phase.DISCUSS);
        assertThat(gdc.relayQueueSize()).isEqualTo(1);
    }
}
