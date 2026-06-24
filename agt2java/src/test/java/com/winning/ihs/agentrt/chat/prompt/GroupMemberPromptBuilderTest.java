package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.asset.group.GroupMember;
import com.winning.ihs.agentrt.asset.group.GroupSeatRef;
import com.winning.ihs.agentrt.chat.group.GroupSessionState;
import com.winning.ihs.agentrt.chat.group.RelayContextBuilder;
import com.winning.ihs.agentrt.chat.group.RelaySeat;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GroupMemberPromptBuilderTest {

    @Test
    void relayTurnUsesOrchestratorTurnAndCoordinatorAsk() {
        GroupMember emolin = new GroupMember();
        emolin.setId("emolin");
        emolin.setKind(GroupSeatRef.Kind.AVATAR);
        emolin.setRole("情绪周期与主线分析师");
        emolin.setSkillFocus(List.of("主线预测"));

        RelayContextBuilder.RelayDispatchContext ctx = new RelayContextBuilder.RelayDispatchContext(
                "emolin", 1, 3, 2, "针对 PCB 分歧做八维扫描");

        String prompt = GroupMemberPromptBuilder.buildRelayTurn(
                emolin, "ses_test", "stock-team", new RelaySeat("emolin", "针对 PCB 分歧做八维扫描", null), ctx);

        assertThat(prompt).contains("<orchestrator-turn>");
        assertThat(prompt).contains("kind=relay");
        assertThat(prompt).contains("<coordinator-ask>");
        assertThat(prompt).contains("PCB");
        assertThat(prompt).doesNotContain("<host-relay>");
        assertThat(prompt).doesNotContain("<prior-turns>");
        assertThat(prompt).contains("skill(\"主线预测\")");
    }

    @Test
    void coordinatorWakeIsThinSignalWithoutPriorTurns() {
        GroupSessionState gdc = GroupSessionState.forSession("ses_wake_prompt");
        gdc.start("stock-team");

        String prompt = GroupMemberPromptBuilder.buildCoordinatorWake("ses_wake_prompt", gdc);

        assertThat(prompt).contains("<orchestrator-turn>");
        assertThat(prompt).contains("wake_relay_drained");
        assertThat(prompt).doesNotContain("<prior-turns>");
        assertThat(prompt).doesNotContain("【主持器】本段接力队列");
        GroupSessionState.remove("ses_wake_prompt");
    }
}
