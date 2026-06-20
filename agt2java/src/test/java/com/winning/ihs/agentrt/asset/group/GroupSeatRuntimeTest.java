package com.winning.ihs.agentrt.asset.group;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.bundle.BundleAssets;
import com.winning.ihs.agentrt.asset.policy.SkillsPolicy;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GroupSeatRuntimeTest {

    @Test
    void ofMergesSeatPolicyIntoInfo() {
        GroupInfo group = new GroupInfo();
        group.setId("stock-team");
        group.setBundleRoot("/tmp/groups/stock-team/.agent");

        GroupMember member = new GroupMember();
        member.setId("emolin");
        member.setKind(GroupSeatRef.Kind.AVATAR);
        member.setAvatarUserCode("admin");
        member.setAvatarId("emolin");
        member.setSkills(SkillsPolicy.builder().allow(List.of("主线预测")).build());

        AgentInfo executor = AgentInfo.builder()
                .name("emolin")
                .skills(SkillsPolicy.builder().allow(List.of("*")).build())
                .build();
        GroupMemberResolved resolved = new GroupMemberResolved(executor, "emolin");

        try (MockedStatic<GroupMemberResolver> resolver = Mockito.mockStatic(GroupMemberResolver.class)) {
            resolver.when(() -> GroupMemberResolver.resolve(member)).thenReturn(resolved);

            GroupSeat seat = GroupSeat.of(group, member, "ses-1", "seat-emolin");

            assertThat(seat).isNotNull();
            assertThat(seat.groupId()).isEqualTo("stock-team");
            assertThat(seat.seatId()).isEqualTo("emolin");
            assertThat(seat.member()).isSameAs(member);
            assertThat(seat.executor()).isSameAs(executor);
            assertThat(seat.info().getSkills().getAllow()).containsExactly("主线预测");
            assertThat(seat.assets()).isNotNull();
            assertThat(seat.assets()).isInstanceOf(BundleAssets.class);
        }
    }

    @Test
    void getReturnsSeatConfigFromGroup() {
        GroupInfo group = new GroupInfo();
        group.setId("demo");
        GroupMember member = new GroupMember();
        member.setId("qc");
        group.setMembers(List.of(member));

        try (MockedStatic<GroupRegistry> registry = Mockito.mockStatic(GroupRegistry.class)) {
            registry.when(() -> GroupRegistry.get("demo")).thenReturn(group);
            assertThat(GroupSeat.get("demo", "qc")).isSameAs(member);
            assertThat(GroupSeat.get("demo", "missing")).isNull();
        }
    }
}
