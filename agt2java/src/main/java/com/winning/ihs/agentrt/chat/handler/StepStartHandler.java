package com.winning.ihs.agentrt.chat.handler;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.utils.Identifier;
import com.winning.ihs.agentrt.chat.state.ProcessorContext;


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
        // 与现有 Java 链路保持一致：step-start 只负责写入与推送，不改变 assistant parts
        MessagePart stepStartPart = MessagePart.stepStartPart(
                Identifier.ascending("part"),
                ctx.getAssistantMessage().getInfo().getSessionId(),
                ctx.getAssistantMessage().getInfo().getId(),
                null
        );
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