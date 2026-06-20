package com.winning.ihs.agentrt.asset.group;

import com.winning.ihs.agentrt.asset.group.EffectiveAgentResolver;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class GroupInfoSeatResolveTest {

    @Test
    void resolvesSeatPrefixedAgentName() {
        GroupInfo g = new GroupInfo();
        GroupMember m = new GroupMember();
        m.setId("emolin");
        m.setKind(GroupSeatRef.Kind.AVATAR);
        m.setAvatarId("emolin");
        g.setMembers(List.of(m));

        assertThat(g.resolveMemberIdByAgent("seat-emolin")).isEqualTo("emolin");
        assertThat(g.isParticipantAgent("seat-emolin")).isTrue();
    }

    @Test
    void mergeSeatOverridesSkills() {
        GroupMember seat = new GroupMember();
        seat.setSkills(com.winning.ihs.agentrt.asset.policy.SkillsPolicy.builder()
                .allow(List.of("主线预测"))
                .build());

        com.winning.ihs.agentrt.asset.agent.AgentInfo base =
                com.winning.ihs.agentrt.asset.agent.AgentInfo.builder()
                        .name("seat-emolin")
                        .skills(com.winning.ihs.agentrt.asset.policy.SkillsPolicy.builder()
                                .allow(List.of("*"))
                                .build())
                        .build();

        com.winning.ihs.agentrt.asset.agent.AgentInfo merged = EffectiveAgentResolver.mergeSeat(base, seat);
        assertThat(merged.getSkills().getAllow()).containsExactly("主线预测");
    }

    @Test
    void onCallDefaultFromSeat() {
        GroupMember m = new GroupMember();
        m.setOnCall(Map.of("default", "请做验真"));
        assertThat(m.getOnCallDefault()).isEqualTo("请做验真");
    }
}
