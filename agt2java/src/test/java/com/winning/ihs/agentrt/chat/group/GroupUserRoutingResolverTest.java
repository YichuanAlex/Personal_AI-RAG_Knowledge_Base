package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.asset.group.GroupInfo;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GroupUserRoutingResolverTest {

    @Test
    void slashDiscussForcesOpenTopicHost() {
        GroupInfo group = sampleGroup();
        GroupRouting explicit = GroupRouting.empty();
        explicit.setSlashCommand("discuss");
        explicit.setMode(GroupRouting.Mode.host);
        explicit.setUtteranceKind(UtteranceKind.OPEN_TOPIC);

        GroupUserRoutingDecision d = GroupUserRoutingResolver.resolve(
                group, "卫宁健康值不值得", explicit, "ses_test");

        assertThat(d.mode()).isEqualTo(GroupRouting.Mode.host);
        assertThat(d.utteranceKind()).isEqualTo(UtteranceKind.OPEN_TOPIC);
        assertThat(d.explicitRouting()).isTrue();
    }

    @Test
    void explicitDirectChipRoutesToSeat() {
        GroupInfo group = sampleGroup();
        GroupRouting explicit = GroupRouting.empty();
        explicit.setMode(GroupRouting.Mode.direct);
        explicit.setSeatIds(java.util.List.of("emolin"));
        explicit.setSource("chip");

        GroupUserRoutingDecision d = GroupUserRoutingResolver.resolve(
                group, "你有什么技能", explicit, "ses_test");

        assertThat(d.isDirect()).isTrue();
        assertThat(d.seatIds()).containsExactly("emolin");
        assertThat(d.explicitRouting()).isTrue();
        assertThat(d.utteranceKind()).isEqualTo(UtteranceKind.DIRECT_QA);
    }

    @Test
    void explicitDirectMultiSeatPreservesOrder() {
        GroupInfo group = sampleGroup();
        com.winning.ihs.agentrt.asset.group.GroupMember ldrone = new com.winning.ihs.agentrt.asset.group.GroupMember();
        ldrone.setId("ldrone");
        ldrone.setDisplayName("龙头席");
        group.setMembers(java.util.List.of(
                group.getMembers().get(0),
                ldrone));

        GroupRouting explicit = GroupRouting.empty();
        explicit.setMode(GroupRouting.Mode.direct);
        explicit.setSeatIds(java.util.List.of("emolin", "ldrone"));
        explicit.setSource("mention");

        GroupUserRoutingDecision d = GroupUserRoutingResolver.resolve(
                group, "今天主线怎么看", explicit, "ses_test");

        assertThat(d.isDirect()).isTrue();
        assertThat(d.explicitRouting()).isTrue();
        assertThat(d.seatIds()).containsExactly("emolin", "ldrone");
    }

    @Test
    void explicitDirectReviewQuestion() {
        GroupInfo group = sampleGroup();
        com.winning.ihs.agentrt.asset.group.GroupMember ldrone = new com.winning.ihs.agentrt.asset.group.GroupMember();
        ldrone.setId("ldrone");
        ldrone.setDisplayName("龙头席");
        com.winning.ihs.agentrt.asset.group.GroupMember fundfl = new com.winning.ihs.agentrt.asset.group.GroupMember();
        fundfl.setId("fundfl");
        fundfl.setDisplayName("资金席");
        group.setMembers(java.util.List.of(group.getMembers().get(0), ldrone, fundfl));

        GroupRouting explicit = GroupRouting.empty();
        explicit.setMode(GroupRouting.Mode.direct);
        explicit.setSeatIds(java.util.List.of("ldrone", "fundfl"));
        explicit.setSource("mention");

        GroupUserRoutingDecision d = GroupUserRoutingResolver.resolve(
                group, "你觉得上面的分析如何", explicit, "ses_test");

        assertThat(d.utteranceKind()).isEqualTo(UtteranceKind.DIRECT_REVIEW);
    }

    @Test
    void plainTextWithoutExplicitRoutingFallsToNeutralHost() {
        GroupInfo group = sampleGroup();
        GroupUserRoutingDecision d = GroupUserRoutingResolver.resolve(
                group, "讨论一下卫宁健康值不值得", GroupRouting.empty(), "ses_test");

        assertThat(d.isHost()).isTrue();
        assertThat(d.utteranceKind()).isEqualTo(UtteranceKind.NEUTRAL);
        assertThat(d.explicitRouting()).isFalse();
    }

    @Test
    void slashContinueRoutesToHost() {
        GroupInfo group = sampleGroup();
        GroupRouting explicit = GroupRouting.empty();
        explicit.setSlashCommand("continue");
        explicit.setMode(GroupRouting.Mode.host);
        explicit.setUtteranceKind(UtteranceKind.CONTINUE);

        GroupUserRoutingDecision d = GroupUserRoutingResolver.resolve(
                group, "请资金席补充", explicit, "ses_test");

        assertThat(d.isHost()).isTrue();
        assertThat(d.utteranceKind()).isEqualTo(UtteranceKind.CONTINUE);
        assertThat(d.explicitRouting()).isTrue();
    }

    @Test
    void leadingAtMentionWithoutExplicitRoutingFallsToNeutralHost() {
        GroupInfo group = sampleGroup();
        GroupUserRoutingDecision d = GroupUserRoutingResolver.resolve(
                group, "@情绪主线席", GroupRouting.empty(), "ses_with_assistant_history");

        assertThat(d.isHost()).isTrue();
        assertThat(d.utteranceKind()).isEqualTo(UtteranceKind.NEUTRAL);
        assertThat(d.explicitRouting()).isFalse();
    }

    @Test
    void slashCloseRoutesToCloseRequest() {
        GroupInfo group = sampleGroup();
        GroupRouting explicit = GroupRouting.empty();
        explicit.setSlashCommand("close");

        GroupUserRoutingDecision d = GroupUserRoutingResolver.resolve(
                group, "结束吧", explicit, "ses_test");

        assertThat(d.isHost()).isTrue();
        assertThat(d.utteranceKind()).isEqualTo(UtteranceKind.CLOSE_REQUEST);
        assertThat(d.explicitRouting()).isTrue();
    }

    private static GroupInfo sampleGroup() {
        GroupInfo g = new GroupInfo();
        g.setId("stock-team");
        g.setCoordinatorAgent("stkhds");
        com.winning.ihs.agentrt.asset.group.GroupMember emolin = new com.winning.ihs.agentrt.asset.group.GroupMember();
        emolin.setId("emolin");
        emolin.setDisplayName("情绪主线席");
        g.setMembers(java.util.List.of(emolin));
        return g;
    }
}
