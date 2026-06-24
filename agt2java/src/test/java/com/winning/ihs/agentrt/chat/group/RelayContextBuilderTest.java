package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.asset.group.GroupInfo;
import com.winning.ihs.agentrt.asset.group.GroupMember;
import com.winning.ihs.agentrt.asset.group.GroupSeatRef;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RelayContextBuilderTest {

    @Test
    void prefersRelayHintOverTopicAndOnCall() {
        GroupInfo group = sampleGroup();
        GroupMember emolin = group.findMember("emolin");
        RelaySeat seat = new RelaySeat("emolin", "针对 PCB 否决点做八维扫描", "ignored-topic");

        String ask = RelayContextBuilder.resolveCoordinatorAsk(
                "ses_test", group.getCoordinatorAgent(), emolin, seat);

        assertThat(ask).contains("PCB");
    }

    @Test
    void usesTopicWhenHintMissing() {
        GroupInfo group = sampleGroup();
        GroupMember fundfl = group.findMember("fundfl");
        RelaySeat seat = new RelaySeat("fundfl", null, "验 CPO 与半导体资金孰强");

        String ask = RelayContextBuilder.resolveCoordinatorAsk(
                "ses_test", "stkhds", fundfl, seat);

        assertThat(ask).contains("CPO");
    }

    @Test
    void minimalFallbackDoesNotUseOnCallDefault() {
        GroupInfo group = sampleGroup();
        GroupMember ldrone = group.findMember("ldrone");
        ldrone.setOnCall(java.util.Map.of("default", "请从龙一角度接力"));
        RelaySeat seat = new RelaySeat("ldrone", null, null);

        String ask = RelayContextBuilder.resolveCoordinatorAsk(
                "ses_test", "stkhds", ldrone, seat);

        assertThat(ask).doesNotContain("龙一角度接力");
        assertThat(ask).contains("session history");
    }

    @Test
    void orchestratorTurnIncludesIndex() {
        GroupSessionState gdc = GroupSessionState.forSession("ses_ctx");
        gdc.start("stock-team");
        gdc.replaceRelaySeats(List.of(
                new RelaySeat("emolin", "h1", null),
                new RelaySeat("ldrone", "h2", null)));

        GroupInfo group = sampleGroup();
        GroupMember emolin = group.findMember("emolin");
        RelayContextBuilder.RelayDispatchContext ctx = RelayContextBuilder.buildMemberRelay(
                "ses_ctx", group, emolin, new RelaySeat("emolin", "h1", null), gdc, 2);

        assertThat(ctx.orchestratorTurnBody()).contains("index=1/2");
        assertThat(ctx.orchestratorTurnBody()).contains("kind=relay");
        GroupSessionState.remove("ses_ctx");
    }

    private static GroupInfo sampleGroup() {
        GroupInfo g = new GroupInfo();
        g.setId("stock-team");
        g.setCoordinatorAgent("stkhds");
        g.setMembers(List.of(
                member("emolin", "情绪周期与主线分析师"),
                member("ldrone", "龙一与中军研判师"),
                member("fundfl", "资金面验真分析师")));
        return g;
    }

    private static GroupMember member(String id, String role) {
        GroupMember m = new GroupMember();
        m.setId(id);
        m.setRole(role);
        m.setKind(GroupSeatRef.Kind.AVATAR);
        return m;
    }
}
