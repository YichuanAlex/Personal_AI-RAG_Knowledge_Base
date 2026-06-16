package com.winning.ihs.agentrt.chat.plugin;

import org.springframework.ai.chat.messages.Message;

/** 单个扩展在某 Phase 的返回结果 */
public record TurnExtensionResult(
        TurnVerdict verdict,
        Message nudge,
        String finishOverride,
        String reason
) {
    public static TurnExtensionResult pass() {
        return new TurnExtensionResult(TurnVerdict.PASS, null, null, null);
    }

    public static TurnExtensionResult retry(Message nudge, String reason) {
        return new TurnExtensionResult(TurnVerdict.RETRY, nudge, null, reason);
    }

    public static TurnExtensionResult complete(String reason) {
        return new TurnExtensionResult(TurnVerdict.COMPLETE, null, "end-turn", reason);
    }

    public static TurnExtensionResult reprocess(Message nudge, String reason) {
        return new TurnExtensionResult(TurnVerdict.REPROCESS, nudge, null, reason);
    }

    public boolean isStrongerThan(TurnVerdict other) {
        return verdictPriority(verdict) > verdictPriority(other);
    }

    private static int verdictPriority(TurnVerdict v) {
        return switch (v) {
            case ABORT -> 50;
            case SUSPEND -> 40;
            case COMPLETE -> 30;
            case REPROCESS -> 25;
            case RETRY -> 20;
            case PASS -> 0;
        };
    }
}
