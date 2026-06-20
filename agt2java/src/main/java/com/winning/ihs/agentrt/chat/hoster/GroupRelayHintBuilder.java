package com.winning.ihs.agentrt.chat.hoster;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.asset.group.GroupInfo;
import com.winning.ihs.agentrt.asset.group.GroupMember;

/**
 * 主持器拼接交棒说明 — hint 优先，其次 {@code seat.on_call.default}，最后用 role 兜底。
 */
public final class GroupRelayHintBuilder {

    private GroupRelayHintBuilder() {}

    public static String buildRelayNote(
            GroupInfo group,
            String previousMemberId,
            RelaySeat nextSeat,
            boolean firstSeat) {
        if (nextSeat == null || nextSeat.memberId() == null || nextSeat.memberId().isBlank()) {
            return null;
        }
        String nextMember = nextSeat.memberId();
        String nextRole = roleLabel(group, nextMember);
        String action = resolveAction(nextSeat, group, nextMember);

        if (firstSeat || previousMemberId == null || previousMemberId.isBlank()) {
            return AgentRTProp.INSTANCE.isZh()
                    ? "议题开始，请 " + nextRole + "（" + nextMember + "）" + action + "。"
                    : "Topic open: " + nextRole + " (" + nextMember + ") " + action + ".";
        }

        String prevRole = roleLabel(group, previousMemberId);
        return AgentRTProp.INSTANCE.isZh()
                ? prevRole + " 已发言，请 " + nextRole + "（" + nextMember + "）" + action + "。"
                : prevRole + " finished; " + nextRole + " (" + nextMember + ") " + action + ".";
    }

    private static String resolveAction(RelaySeat seat, GroupInfo group, String memberId) {
        if (seat.hint() != null && !seat.hint().isBlank()) {
            return seat.hint();
        }
        GroupMember member = group != null ? group.findMember(memberId) : null;
        if (member != null && member.getOnCallDefault() != null && !member.getOnCallDefault().isBlank()) {
            return member.getOnCallDefault();
        }
        if (member != null && member.getRole() != null && !member.getRole().isBlank()) {
            return AgentRTProp.INSTANCE.isZh()
                    ? "请以「" + member.getRole() + "」视角接力"
                    : "relay as " + member.getRole();
        }
        return AgentRTProp.INSTANCE.isZh() ? "请接力发言" : "please relay";
    }

    private static String roleLabel(GroupInfo group, String memberId) {
        if (group == null || memberId == null) return memberId != null ? memberId : "";
        GroupMember member = group.findMember(memberId);
        if (member != null && member.getRole() != null && !member.getRole().isBlank()) {
            return member.getRole();
        }
        return memberId;
    }
}
