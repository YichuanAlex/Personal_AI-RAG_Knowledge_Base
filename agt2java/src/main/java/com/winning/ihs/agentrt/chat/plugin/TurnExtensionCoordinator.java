package com.winning.ihs.agentrt.chat.plugin;

import com.winning.ihs.agentrt.chat.handler.AfterLoopHandler;
import com.winning.ihs.agentrt.chat.handler.AfterLoopResult;
import com.winning.ihs.agentrt.chat.input.SessionProcessInput;
import com.winning.ihs.agentrt.chat.loop.SessionProcessor;
import com.winning.ihs.agentrt.chat.state.ProcessorContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 将 TurnExtensionRegistry 裁决结果应用到 SessionProcessor 主循环 */
public final class TurnExtensionCoordinator {

    private static final Logger log = LoggerFactory.getLogger(TurnExtensionCoordinator.class);

    private TurnExtensionCoordinator() {}

    public static void runPreflight(
            ProcessorContext ctx,
            SessionProcessInput input,
            String agentName,
            String userText) {
        TurnExtensionBootstrap.init();
        TurnContext turnCtx = TurnContext.forSession(ctx, input, agentName, userText);
        TurnPhaseOutcome outcome = TurnExtensionRegistry.run(TurnPhase.PREFLIGHT, turnCtx);
        TurnExtensionRegistry.apply(outcome, turnCtx);
        if (outcome.reason() != null) {
            log.debug("PREFLIGHT outcome: {} ({})", outcome.verdict(), outcome.reason());
        }
    }

    public static PhaseRunResult runPhase(
            TurnPhase phase,
            ProcessorContext ctx,
            SessionProcessInput input,
            String agentName,
            String userText) {
        TurnExtensionBootstrap.init();
        TurnContext turnCtx = TurnContext.forSession(ctx, input, agentName, userText);
        TurnPhaseOutcome outcome = TurnExtensionRegistry.run(phase, turnCtx);
        TurnExtensionRegistry.apply(outcome, turnCtx);

        if (outcome.shouldAbort()) {
            ctx.getAssistantMessage().getInfo().setFinish("aborted");
            return new PhaseRunResult.Done(AfterLoopHandler.run(ctx));
        }
        if (outcome.shouldSuspend()) {
            ctx.setSuspended(true);
            return new PhaseRunResult.Done(AfterLoopResult.SUSPEND);
        }
        if (outcome.shouldCompleteTurn()) {
            String finish = outcome.finishOverride() != null ? outcome.finishOverride() : "end-turn";
            ctx.getAssistantMessage().getInfo().setFinish(finish);
            log.debug("Turn phase {} complete: {}", phase, outcome.reason());
            return new PhaseRunResult.Done(AfterLoopHandler.run(ctx));
        }
        if (outcome.shouldContinueLoop()) {
            log.debug("Turn phase {} retry: {}", phase, outcome.reason());
            return PhaseRunResult.RETRY;
        }
        return PhaseRunResult.PASS;
    }

    public static AfterLoopResult runPostTurn(
            ProcessorContext ctx,
            SessionProcessInput input,
            String agentName,
            String userText,
            AfterLoopResult current) {
        TurnExtensionBootstrap.init();
        TurnContext turnCtx = TurnContext.forPostTurn(ctx, input, agentName, userText, current);
        TurnPhaseOutcome outcome = TurnExtensionRegistry.run(TurnPhase.POST_TURN, turnCtx);
        TurnExtensionRegistry.apply(outcome, turnCtx);

        if (outcome.shouldCompleteTurn()) {
            String finish = outcome.finishOverride() != null ? outcome.finishOverride() : "end-turn";
            ctx.getAssistantMessage().getInfo().setFinish(finish);
            return AfterLoopResult.CONTINUE;
        }
        if (outcome.shouldReprocess()) {
            ctx.getAssistantMessage().getInfo().setFinish(null);
            return SessionProcessor.process(input);
        }
        return current;
    }
}
