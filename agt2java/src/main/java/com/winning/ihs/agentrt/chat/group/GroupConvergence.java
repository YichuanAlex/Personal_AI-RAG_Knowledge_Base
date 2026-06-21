package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.asset.group.GroupInfo;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 会商收敛 — 硬上限安全网（max_rounds / max_duration）；裁量收敛由总管 LLM 决定。 */
public final class GroupConvergence {

    public record Decision(boolean shouldConverge, boolean needsArbitration, String reason) {}

    private static final Map<String, Long> START_AT = new ConcurrentHashMap<>();

    private GroupConvergence() {}

    public static void startDiscussion(String groupSessionId) {
        START_AT.put(groupSessionId, System.currentTimeMillis());
    }

    public static void clear(String groupSessionId) {
        START_AT.remove(groupSessionId);
    }

    public static Decision evaluate(String groupSessionId, int currentRound, GroupInfo.Convergence cfg) {
        long startAt = START_AT.getOrDefault(groupSessionId, System.currentTimeMillis());
        long elapsed = System.currentTimeMillis() - startAt;
        return evaluateHardLimits(currentRound, elapsed, cfg);
    }

    /** 纯函数（便于单测）。 */
    public static Decision evaluateHardLimits(int currentRound, long elapsedMs, GroupInfo.Convergence cfg) {
        if (cfg == null) {
            cfg = new GroupInfo.Convergence();
        }
        if (currentRound >= cfg.getMaxRounds()) {
            return new Decision(true, false, "max_rounds");
        }
        if (elapsedMs >= cfg.getMaxDurationMs()) {
            return new Decision(true, false, "max_duration");
        }
        return new Decision(false, false, "continue");
    }
}
