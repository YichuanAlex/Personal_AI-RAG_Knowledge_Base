package com.winning.ihs.agentrt.chat.handler;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.utils.Identifier;
import com.winning.ihs.agentrt.chat.state.ProcessorContext;
import com.winning.ihs.agentrt.msg.core.MsgPartType;


/**
 * Handles step lifecycle events during streaming.
 * Mirrors TS StepHandler.ts 1:1.
 *
 * Method: handleStartStep(ctx) — create snapshot, write step-start part
 */
public class StepStartHandler {
    /**
     * Handle start-step event — create snapshot and step-start part.
     * Mirrors TS StepHandler.handleStartStep(ctx).
     */
    public static void handleStartStep(ProcessorContext ctx) {
        long requestAt = ctx.getLlmRequestStartedAt() != null
                ? ctx.getLlmRequestStartedAt()
                : System.currentTimeMillis();
        MessagePart stepStartPart = MessagePart.builder()
                .type(MsgPartType.STEP_START)
                .id(Identifier.ascending("part"))
                .sessionID(ctx.getAssistantMessage().getInfo().getSessionId())
                .messageID(ctx.getAssistantMessage().getInfo().getId())
                .startTime(requestAt)
                .build();
        ctx.setCurrentStepStart(stepStartPart);
        persistPart(stepStartPart);
        ctx.emitPartUpdated(stepStartPart, null);
    }

    private static void persistPart(MessagePart part) {
        if (part == null || MessageService.INSTANCE == null) {
            return;
        }
        MessageService.INSTANCE.updatePart(part);
    }
}