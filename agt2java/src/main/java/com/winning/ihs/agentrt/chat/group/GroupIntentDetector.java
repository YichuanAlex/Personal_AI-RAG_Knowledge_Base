package com.winning.ihs.agentrt.chat.group;

/** 群组会商话术检测 — 总管 assistant 是否宣布进入执行/结束会商。 */
public final class GroupIntentDetector {

    private GroupIntentDetector() {}

    public static boolean announcesDiscussionEnd(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        String lower = text.trim().toLowerCase();
        return lower.contains("会商结束") || lower.contains("讨论结束")
                || lower.contains("进入执行") || lower.contains("开始派活")
                || lower.contains("下面派活")
                || lower.contains("discussion ended") || lower.contains("enter execute")
                || lower.contains("start dispatch");
    }
}
