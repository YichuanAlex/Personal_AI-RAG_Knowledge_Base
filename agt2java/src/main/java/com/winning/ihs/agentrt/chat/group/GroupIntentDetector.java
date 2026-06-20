package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.core.config.AgentRTProp;

import java.util.List;

/**
 * 群组会商意图检测 — 区分讨论（DISCUSS）与执行（EXECUTE）。
 */
public final class GroupIntentDetector {

    public enum Intent { DISCUSS, EXECUTE, NEUTRAL }

    private static final List<String> EXECUTE_ZH = List.of(
            "直接做", "直接执行", "别讨论", "不用讨论", "派活", "拉报告", "去做",
            "开始执行", "执行任务", "帮我查", "拉数据", "出报告", "动手"
    );
    private static final List<String> EXECUTE_EN = List.of(
            "just do", "execute", "skip discussion", "dispatch", "run task", "pull report"
    );
    private static final List<String> DISCUSS_ZH = List.of(
            "讨论", "会商", "圆桌", "听听", "意见", "值不值得", "怎么看", "要不要", "议一议"
    );
    private static final List<String> DISCUSS_EN = List.of(
            "discuss", "round table", "opinions", "worth it", "debate"
    );

    private GroupIntentDetector() {}

    public static Intent detect(String text) {
        if (text == null || text.isBlank()) return Intent.NEUTRAL;
        String lower = text.trim().toLowerCase();
        boolean execute = containsAny(lower, EXECUTE_ZH) || containsAny(lower, EXECUTE_EN);
        boolean discuss = containsAny(lower, DISCUSS_ZH) || containsAny(lower, DISCUSS_EN);
        if (execute && !discuss) return Intent.EXECUTE;
        if (discuss && !execute) return Intent.DISCUSS;
        if (execute) return Intent.EXECUTE;
        return Intent.NEUTRAL;
    }

    public static boolean announcesDiscussionEnd(String text) {
        if (text == null || text.isBlank()) return false;
        String lower = text.trim().toLowerCase();
        return lower.contains("会商结束") || lower.contains("讨论结束")
                || lower.contains("进入执行") || lower.contains("开始派活")
                || lower.contains("下面派活")
                || lower.contains("discussion ended") || lower.contains("enter execute")
                || lower.contains("start dispatch");
    }

    private static boolean containsAny(String lower, List<String> hints) {
        for (String h : hints) {
            if (lower.contains(h.toLowerCase())) return true;
        }
        return false;
    }
}
