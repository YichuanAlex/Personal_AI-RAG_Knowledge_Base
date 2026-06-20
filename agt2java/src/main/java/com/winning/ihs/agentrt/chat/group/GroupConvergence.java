package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.asset.group.GroupInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 三层收敛机制 — 判断讨论是否应停止并形成汇总。
 *
 * <ol>
 *   <li>后端机械预判：信号扫描（连续 quiet_rounds 无新观点 / 全 agree 无 object / openConcerns 清空）。</li>
 *   <li>总管裁量：本类只产出「建议收敛」标记，最终由总管决定（见编排器）。</li>
 *   <li>硬上限：max_rounds / max_duration 作为安全网，触及即强制收敛。</li>
 * </ol>
 *
 * <p>同时维护按群组会话累积的发言信号（可选；无外部写入时仅依赖硬上限与总管裁量）。
 */
public final class GroupConvergence {

    /** 单条发言的收敛相关信号。 */
    public record Signal(int round, String stance, boolean hasNewInfo, int openConcerns) {}

    /** 收敛判定结果。 */
    public record Decision(boolean shouldConverge, boolean needsArbitration, String reason) {}

    /** 按群组会话累积的发言信号。 */
    private static final Map<String, List<Signal>> SIGNALS = new ConcurrentHashMap<>();
    /** 讨论开始时间戳（毫秒）。 */
    private static final Map<String, Long> START_AT = new ConcurrentHashMap<>();

    private GroupConvergence() {}

    public static void startDiscussion(String groupSessionId) {
        SIGNALS.put(groupSessionId, new ArrayList<>());
        START_AT.put(groupSessionId, System.currentTimeMillis());
    }

    public static void recordSignal(String groupSessionId, Signal signal) {
        if (groupSessionId == null || signal == null) return;
        SIGNALS.computeIfAbsent(groupSessionId, k -> new ArrayList<>()).add(signal);
    }

    public static void clear(String groupSessionId) {
        SIGNALS.remove(groupSessionId);
        START_AT.remove(groupSessionId);
    }

    /** 基于会话累积信号评估收敛（供编排器调用）。 */
    public static Decision evaluate(String groupSessionId, int currentRound, GroupInfo.Convergence cfg) {
        List<Signal> signals = SIGNALS.getOrDefault(groupSessionId, List.of());
        long startAt = START_AT.getOrDefault(groupSessionId, System.currentTimeMillis());
        long elapsed = System.currentTimeMillis() - startAt;
        return evaluate(signals, currentRound, elapsed, cfg);
    }

    /**
     * 纯函数评估（便于单测）。
     *
     * @param signals      全部发言信号
     * @param currentRound 当前已完成的轮次
     * @param elapsedMs    讨论已历时
     * @param cfg          收敛配置
     */
    public static Decision evaluate(List<Signal> signals, int currentRound, long elapsedMs, GroupInfo.Convergence cfg) {
        if (cfg == null) cfg = new GroupInfo.Convergence();

        boolean hasOpenObjection = signals.stream().anyMatch(s -> "object".equals(s.stance()));

        // 第 3 层：硬上限（最高优先，安全网）
        if (currentRound >= cfg.getMaxRounds()) {
            return new Decision(true, false, "max_rounds");
        }
        if (elapsedMs >= cfg.getMaxDurationMs()) {
            return new Decision(true, false, "max_duration");
        }

        // 第 1 层：信号扫描
        // 1a. 连续 quiet_rounds 轮无新观点
        if (currentRound >= cfg.getQuietRounds() && quietForLastRounds(signals, currentRound, cfg.getQuietRounds())) {
            if (cfg.isRequireNoObjection() && hasOpenObjection) {
                return new Decision(false, true, "quiet_but_objection");
            }
            return new Decision(true, false, "quiet_rounds");
        }
        // 1b. 全 agree 且无 object 且 openConcerns 清空（仅在已有发言时）
        if (!signals.isEmpty() && allAgreeNoOpenConcerns(signals)) {
            return new Decision(true, false, "consensus");
        }

        // 未达收敛；若有未决异议提示需裁决
        if (cfg.isRequireNoObjection() && hasOpenObjection) {
            return new Decision(false, true, "pending_objection");
        }
        return new Decision(false, false, "continue");
    }

    /** 最近 n 轮是否全部无新观点。 */
    private static boolean quietForLastRounds(List<Signal> signals, int currentRound, int n) {
        int from = currentRound - n + 1;
        boolean sawAny = false;
        for (Signal s : signals) {
            if (s.round() >= from && s.round() <= currentRound) {
                sawAny = true;
                if (s.hasNewInfo()) return false;
            }
        }
        return sawAny;
    }

    /** 全部发言均为 agree/neutral，无 object，且无残留 openConcerns。 */
    private static boolean allAgreeNoOpenConcerns(List<Signal> signals) {
        for (Signal s : signals) {
            if ("object".equals(s.stance())) return false;
            if (s.openConcerns() > 0) return false;
        }
        return true;
    }
}
