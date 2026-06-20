package com.winning.ihs.agentrt.chat.hoster;

import com.winning.ihs.agentrt.asset.group.GroupInfo;
import com.winning.ihs.agentrt.asset.group.GroupMember;
import com.winning.ihs.agentrt.asset.group.GroupSeatRef;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GroupRelayHintBuilderTest {

    @Test
    void firstSeatWithHint() {
        GroupInfo group = sampleGroup();
        String note = GroupRelayHintBuilder.buildRelayNote(
                group, null, new RelaySeat("emolin", "请先定调情绪与主线 Grade", null), true);
        assertThat(note).contains("emolin");
        assertThat(note).contains("定调");
    }

    @Test
    void middleSeatUsesPreviousRole() {
        GroupInfo group = sampleGroup();
        String note = GroupRelayHintBuilder.buildRelayNote(
                group, "emolin", new RelaySeat("ldrone", "请从龙一角度接力", null), false);
        assertThat(note).contains("ldrone");
        assertThat(note).contains("龙一");
    }

    @Test
    void fallbackWhenNoHint() {
        GroupInfo group = sampleGroup();
        String note = GroupRelayHintBuilder.buildRelayNote(
                group, "emolin", new RelaySeat("fundfl", null, null), false);
        assertThat(note).contains("资金面验真");
        assertThat(note).contains("fundfl");
    }

    @Test
    void usesOnCallDefaultBeforeRole() {
        GroupInfo group = sampleGroup();
        GroupMember ldrone = group.findMember("ldrone");
        ldrone.setOnCall(java.util.Map.of("default", "请从龙一角度接力"));
        String note = GroupRelayHintBuilder.buildRelayNote(
                group, "emolin", new RelaySeat("ldrone", null, null), false);
        assertThat(note).contains("龙一角度接力");
    }

    private static GroupInfo sampleGroup() {
        GroupInfo g = new GroupInfo();
        g.setId("stock-team");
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
