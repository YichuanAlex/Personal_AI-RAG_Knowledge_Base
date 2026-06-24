package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.asset.group.GroupInfo;
import com.winning.ihs.agentrt.asset.group.GroupMember;

/**
 * 群组 relay 拟合上下文 — 薄节拍信号 + 动态 {@code coordinator-ask}（hint → topic → 总管正文抽取 → 极简 fallback）。
 */
public final class RelayContextBuilder {

    public record RelayDispatchContext(
            String memberId,
            int seatIndex,
            int segmentSize,
            int queueRemaining,
            String coordinatorAsk) {

        public String orchestratorTurnBody() {
            return "seat=" + memberId
                    + " index=" + seatIndex + "/" + segmentSize
                    + " queue_remaining=" + queueRemaining
                    + " kind=relay";
        }
    }

    private RelayContextBuilder() {}

    public static RelayDispatchContext buildMemberRelay(
            String sessionId,
            GroupInfo group,
            GroupMember member,
            RelaySeat seat,
            GroupSessionState gdc,
            int queueSizeBeforePop) {
        String memberId = seat != null ? seat.memberId() : member.getId();
        int segmentSize = Math.max(gdc.getRelaySegmentSize(), queueSizeBeforePop);
        int queueRemaining = Math.max(0, queueSizeBeforePop - 1);
        int seatIndex = segmentSize > 0 ? segmentSize - queueRemaining : 1;

        String coordinator = group != null ? group.getCoordinatorAgent() : null;
        String ask = resolveCoordinatorAsk(sessionId, coordinator, member, seat);

        return new RelayDispatchContext(memberId, seatIndex, segmentSize, queueRemaining, ask);
    }

    static String resolveCoordinatorAsk(
            String sessionId,
            String coordinatorAgent,
            GroupMember member,
            RelaySeat seat) {
        if (seat != null && seat.hint() != null && !seat.hint().isBlank()) {
            return seat.hint().trim();
        }
        if (seat != null && seat.topic() != null && !seat.topic().isBlank()) {
            return seat.topic().trim();
        }
        String extracted = CoordinatorAskParser.extractForMember(
                sessionId, coordinatorAgent, member.getId(), member);
        if (extracted != null && !extracted.isBlank()) {
            return extracted.trim();
        }
        return minimalFallback(member);
    }

    /** relay 路径不使用 seat.on_call 配置。 */
    static String minimalFallback(GroupMember member) {
        boolean zh = AgentRTProp.INSTANCE.isZh();
        String role = member != null && member.getRole() != null && !member.getRole().isBlank()
                ? member.getRole().trim()
                : (member != null ? member.getId() : "");
        return zh
                ? "请结合 user-topic 与主会话已有发言，从「" + role + "」专业视角给出可核验判断。"
                : "Using user-topic and session history, give verifiable judgment from role: " + role + ".";
    }

    /**
     * {@code relay_queue} 设队时：hint 为空则从总管当前轮正文抽取 topic 写入队列（方案 C）。
     */
    public static String enrichTopicWhenHintMissing(
            String sessionId,
            String coordinatorAgent,
            String memberId,
            GroupInfo group) {
        if (group == null || memberId == null || memberId.isBlank()) {
            return null;
        }
        GroupMember member = group.findMember(memberId.trim());
        if (member == null) {
            return null;
        }
        return CoordinatorAskParser.extractForMember(
                sessionId, coordinatorAgent, memberId.trim(), member);
    }
}
