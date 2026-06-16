package com.winning.ihs.agentrt.chat.plugin;

import org.springframework.ai.chat.messages.Message;

/** Registry 聚合后的 Phase 执行结果 */
public final class TurnPhaseOutcome {

    private final TurnVerdict verdict;
    private final Message nudge;
    private final String finishOverride;
    private final String reason;

    public TurnPhaseOutcome(TurnVerdict verdict, Message nudge, String finishOverride, String reason) {
        this.verdict = verdict;
        this.nudge = nudge;
        this.finishOverride = finishOverride;
        this.reason = reason;
    }

    public static TurnPhaseOutcome pass() {
        return new TurnPhaseOutcome(TurnVerdict.PASS, null, null, null);
    }

    public TurnVerdict verdict() { return verdict; }
    public Message nudge() { return nudge; }
    public String finishOverride() { return finishOverride; }
    public String reason() { return reason; }

    public boolean shouldContinueLoop() { return verdict == TurnVerdict.RETRY; }
    public boolean shouldCompleteTurn() { return verdict == TurnVerdict.COMPLETE; }
    public boolean shouldReprocess() { return verdict == TurnVerdict.REPROCESS; }
    public boolean shouldSuspend() { return verdict == TurnVerdict.SUSPEND; }
    public boolean shouldAbort() { return verdict == TurnVerdict.ABORT; }
}
