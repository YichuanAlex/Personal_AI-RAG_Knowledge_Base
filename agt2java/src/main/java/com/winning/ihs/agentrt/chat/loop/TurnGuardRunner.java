package com.winning.ihs.agentrt.chat.loop;

import com.winning.ihs.agentrt.chat.plugin.TurnExtensionCoordinator;
import com.winning.ihs.agentrt.chat.handler.AfterLoopResult;
import com.winning.ihs.agentrt.chat.input.SessionProcessInput;
import com.winning.ihs.agentrt.chat.state.ProcessorContext;
import com.winning.ihs.agentrt.msg.core.ChatMessage;

/**
 * @deprecated 使用 {@link TurnExtensionCoordinator#runPostTurn} 代替。
 */
@Deprecated
public final class TurnGuardRunner {

    private TurnGuardRunner() {}

    /** @deprecated 委托 {@link TurnExtensionCoordinator#runPostTurn} */
    @Deprecated
    public record GuardResult(AfterLoopResult afterLoopResult) {}

    /** @deprecated */
    @Deprecated
    public static GuardResult runNudges(
            String sessionId,
            String agentName,
            ChatMessage assistantMessage,
            ProcessorContext ctx,
            AfterLoopResult currentResult,
            SessionProcessInput processInput,
            String userText) {
        AfterLoopResult result = TurnExtensionCoordinator.runPostTurn(
                ctx, processInput, agentName, userText, currentResult);
        return new GuardResult(result);
    }
}
