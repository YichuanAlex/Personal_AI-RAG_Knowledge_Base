package com.winning.ihs.agentrt.chat.handler;

import com.winning.ihs.agentrt.chat.state.ProcessorContext;

/**
    * reasoning 的统一阶段处理器（START/DELTA/END）
 */
final class ReasonPhaseHandler {

    private ReasonPhaseHandler() {}

    static void handle(StreamPhase phase, ProcessorContext ctx, String reasoningId, String delta) {
        if (reasoningId == null || reasoningId.isBlank()) {
            return;
        }
        switch (phase) {
            case START -> ReasonHandler.handleStart(reasoningId, ctx);
            case DELTA -> {
                if (delta != null && !delta.isEmpty()) {
                    ReasonHandler.handleDelta(reasoningId, delta, ctx);
                }
            }
            case END -> ReasonHandler.handleEnd(reasoningId, ctx);
        }
    }
}
