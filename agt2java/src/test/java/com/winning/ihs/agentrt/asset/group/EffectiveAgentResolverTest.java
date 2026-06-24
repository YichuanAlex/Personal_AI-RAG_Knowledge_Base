package com.winning.ihs.agentrt.asset.group;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.policy.SkillsPolicy;
import com.winning.ihs.agentrt.asset.group.GroupMember;
import com.winning.ihs.agentrt.asset.group.GroupMemberResolver;
import com.winning.ihs.agentrt.asset.group.GroupMemberResolved;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EffectiveAgentResolverTest {

    @Test
    void resolveEffectiveAgentUsesGroupMemberResolverWhenBaseIsNull() {
        GroupMember seat = new GroupMember();
        seat.setId("ldrone");
        seat.setKind(GroupSeatRef.Kind.AVATAR);
        seat.setAvatarUserCode("admin");
        seat.setAvatarId("ldrone");
        seat.setSkills(SkillsPolicy.builder().allow(List.of("主线龙一")).build());

        AgentInfo avatar = AgentInfo.builder()
                .name("seat-ldrone")
                .skills(SkillsPolicy.builder().allow(List.of("*")).build())
                .build();

        GroupMemberResolved resolved = new GroupMemberResolved(avatar, "seat-ldrone");

        try (MockedStatic<GroupSeatScope> seatScope = Mockito.mockStatic(GroupSeatScope.class, Mockito.CALLS_REAL_METHODS);
             MockedStatic<GroupMemberResolver> memberResolver = Mockito.mockStatic(GroupMemberResolver.class)) {
            seatScope.when(() -> GroupSeatScope.findSeat("ses-1", "seat-ldrone")).thenReturn(seat);
            memberResolver.when(() -> GroupMemberResolver.resolve(seat)).thenReturn(resolved);

            AgentInfo effective = EffectiveAgentResolver.resolveEffectiveAgent("ses-1", "seat-ldrone", null);
            assertThat(effective).isNotNull();
            assertThat(effective.getName()).isEqualTo("seat-ldrone");
            assertThat(effective.getSkills().getAllow()).containsExactly("主线龙一");
        }
    }

    @Test
    void mergeSeatOverridesSkills() {
        GroupMember seat = new GroupMember();
        seat.setSkills(SkillsPolicy.builder().allow(List.of("主线预测")).build());

        AgentInfo base = AgentInfo.builder()
                .name("seat-emolin")
                .skills(SkillsPolicy.builder().allow(List.of("*")).build())
                .build();

        AgentInfo merged = EffectiveAgentResolver.mergeSeat(base, seat);
        assertThat(merged.getSkills().getAllow()).containsExactly("主线预测");
    }
}
