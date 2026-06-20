package com.winning.ihs.agentrt.chat.hoster;

/**
 * 接力队列中的一席 — 成员 id + 可选交棒 hint/topic。
 */
public record RelaySeat(String memberId, String hint, String topic) {

    public RelaySeat {
        if (memberId != null) {
            memberId = memberId.trim();
        }
        if (hint != null) {
            hint = hint.trim();
            if (hint.isEmpty()) hint = null;
        }
        if (topic != null) {
            topic = topic.trim();
            if (topic.isEmpty()) topic = null;
        }
    }

    public RelaySeat(String memberId) {
        this(memberId, null, null);
    }

    public static RelaySeat ofMember(String memberId) {
        return new RelaySeat(memberId, null, null);
    }
}
