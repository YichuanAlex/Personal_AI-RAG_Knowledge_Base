package com.winning.ihs.agentrt.chat.handler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.chat.state.ProcessorContext;

import com.winning.ihs.agentrt.msg.part.ToolState;

import java.util.List;
import java.util.Map;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;


/**
 * Post-loop cleanup handler. Mirrors TS AfterLoopHandler.
 *
 * TS AfterLoopHandler.run(ctx) does:
 * 1. If ctx.snapshot exists → generate patch from snapshot, write PatchPart
 * 2. Finalize all incomplete tool parts (status != completed && status != error) → set error
 * 3. Write finish on assistant message (time.completed)
 * 4. Return "compact" | "stop" | "continue" based on:
 *    - ctx.needsCompaction → "compact"
 *    - ctx.blocked → "stop"
 *    - assistantMessage.error → "stop"
 *    - otherwise → "continue"
 */
public class AfterLoopHandler {
    private static final Logger log = LoggerFactory.getLogger(AfterLoopHandler.class);


    /**
     * Run post-loop cleanup. Mirrors TS AfterLoopHandler.run(ctx).
     */
    public static AfterLoopResult run(ProcessorContext ctx) {
        // 1. Finalize incomplete tool parts (mirrors TS AfterLoopHandler incomplete tool cleanup)
        List<MessagePart> parts = ctx.getAssistantMessage().getParts();
        for (MessagePart part : parts) {
            if (part.getType() == MsgPartType.TOOL && part.getState() != null) {
                ToolState.ToolStatus status = part.getState().getStatus();
                if (status != ToolState.ToolStatus.COMPLETED && status != ToolState.ToolStatus.ERROR) {
                    // Mark as error — "Tool execution aborted" (mirrors TS)
                    ToolState errorState = ToolState.error(
                            part.getState().getInput(),
                            "Tool execution aborted",
                            part.getState().getStartTime()
                    );
                    part.setState(errorState);
                    persistPart(part);
                    log.warn("Finalized incomplete tool part: callId={}, tool={}",
                            part.getCallID(), part.getTool());
                }
            }
        }

        // 2. Write finish on assistant message (mirrors TS ctx.input.assistantMessage.time.completed)
        MessageInfo info = ctx.getAssistantMessage().getInfo();
        info.setUpdatedAt(System.currentTimeMillis());
        if (info.getFinish() == null) {
            // If no finish reason was set during stream, set it based on what happened
            if (ctx.hasToolCalls()) {
                info.setFinish("tool-calls");
            } else if (ctx.isBlocked()) {
                info.setFinish("error");
            } else {
                info.setFinish("end-turn");
            }
        }
        persistMessage(info);

        // Broadcast final message.updated so frontend knows the assistant turn is finished
        ctx.emitMessageUpdated(info);

        // 3. Determine result (mirrors TS return logic)
        if (ctx.isNeedsCompaction()) return AfterLoopResult.COMPACT;
        if (ctx.isBlocked()) return AfterLoopResult.STOP;
        if (info.getError() != null) return AfterLoopResult.STOP;

        // Check for Interact suspend
        if (ctx.isSuspended()) return AfterLoopResult.SUSPEND;

        return AfterLoopResult.CONTINUE;
    }

    private static void persistPart(MessagePart part) {
        if (part == null || MessageService.INSTANCE == null) {
            return;
        }
        MessageService.INSTANCE.updatePart(part);
    }

    private static void persistMessage(MessageInfo info) {
        if (info == null || MessageService.INSTANCE == null) {
            return;
        }
        MessageService.INSTANCE.updateMessage(info);
    }
}