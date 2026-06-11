package com.winning.ihs.agentrt.chat.handler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.chat.compact.L0TokenEstimatorV2;
import com.winning.ihs.agentrt.chat.state.ProcessorContext;
import com.winning.ihs.agentrt.core.config.AgentRTProp;

import com.winning.ihs.agentrt.base.utils.Identifier;
import com.winning.ihs.agentrt.msg.token.TokenUsage;
import com.winning.ihs.agentrt.base.model.MessagePart;


/**
 * Handles finish-step event with usage/cost data.
 * Mirrors TS FinishStepHandler.ts 1:1.
 *
 * Method: handle(value, ctx) — write step-finish part with usage/cost
 */
public class StepFinishHandler {
    private static final Logger log = LoggerFactory.getLogger(StepFinishHandler.class);

    /**
     * Handle finish-step event — write step-finish part with usage/cost, check overflow.
     * Mirrors TS FinishStepHandler.handle(value, streamInput, ctx).
     */
    public static void handle(String finishReason, TokenUsage tokens, ProcessorContext ctx) {
        TokenUsage safeTokens = tokens;
        if (safeTokens == null) {
            safeTokens = TokenUsage.builder().input(0).output(0).reasoning(0).build();
        }
        double cost = estimateCost(safeTokens, ctx.getModelId());

        MessagePart stepFinishPart = MessagePart.stepFinishPart(
                Identifier.ascending("part"),
                ctx.getAssistantMessage().getInfo().getSessionId(),
                ctx.getAssistantMessage().getInfo().getId(),
                finishReason,
                cost,
                safeTokens
        );
        persistPart(stepFinishPart);
        ctx.emitPartUpdated(stepFinishPart, null);
        ctx.getAssistantMessage().getParts().add(stepFinishPart);

        MessageInfo info = ctx.getAssistantMessage().getInfo();
        long now = System.currentTimeMillis();
        info.setCompletedAt(now);
        info.setUpdatedAt(now);
        info.setFinish(finishReason);
        info.setCost(cost);
        info.setTokens(safeTokens);
        if (info.getModel() == null && ctx.getModelId() != null) {
            info.setModel(ctx.getModelId());
        }
        persistMessage(info);
        ctx.emitMessageUpdated(info);

        if (safeTokens != null && isOverflow(safeTokens, ctx.getModelId())) {
            ctx.setNeedsCompaction(true);
            log.info("Overflow detected for session {}, setting needsCompaction=true", ctx.getSessionID());
        }
    }

    /**
     * Compute cost from token usage. Mirrors TS Session.getUsage cost calculation.
     */
    private static double estimateCost(TokenUsage tokens, String modelId) {
        if (tokens == null) return 0.0;
        double p = (modelId != null && modelId.contains("glm")) ? 0.001 / 1000 : 0.0;
        return tokens.getInput() * p + tokens.getOutput() * p;
    }

    /**
     * Check if token usage exceeds context window limits.
     * Uses model-specific token limit and configurable post-check ratio.
     */
    private static boolean isOverflow(TokenUsage tokens, String modelId) {
        int total = tokens.getInput() + tokens.getOutput() + tokens.getReasoning();
        int contextLimit = L0TokenEstimatorV2.getModelTokenLimit(modelId);
        double ratio = AgentRTProp.INSTANCE.getCompaction().getOverflow().getPostCheckRatio();
        return total > contextLimit * ratio;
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