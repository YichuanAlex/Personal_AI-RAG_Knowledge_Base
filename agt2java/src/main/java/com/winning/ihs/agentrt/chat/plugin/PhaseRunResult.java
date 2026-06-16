package com.winning.ihs.agentrt.chat.plugin;

import com.winning.ihs.agentrt.chat.handler.AfterLoopResult;

/** Turn Phase 调度结果 */
public sealed interface PhaseRunResult {

    PhaseRunResult PASS = new Pass();
    PhaseRunResult RETRY = new Retry();

    record Pass() implements PhaseRunResult {}
    record Retry() implements PhaseRunResult {}
    record Done(AfterLoopResult result) implements PhaseRunResult {}
}
