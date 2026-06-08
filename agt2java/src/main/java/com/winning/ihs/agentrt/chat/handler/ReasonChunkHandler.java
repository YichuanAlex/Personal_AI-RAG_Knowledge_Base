package com.winning.ihs.agentrt.chat.handler;

import com.winning.ihs.agentrt.chat.state.ProcessorContext;
import org.springframework.ai.chat.messages.AssistantMessage;

import java.util.Map;

/**
    * 处理流式响应中的 reasoning 生命周期（start/delta/end）
 */
final class ReasonChunkHandler {

    private ReasonChunkHandler() {}

    static void handleChunk(AssistantMessage msg, StreamState state, ProcessorContext ctx) {
        Map<String, Object> metadata = msg.getMetadata();
        String text = msg.getText();
        if (metadata != null) {
            Object rcObj = metadata.get("reasoningContent");
            if (rcObj instanceof String rc && !rc.isEmpty()) {
                if (!state.reasoningStarted.get()) {
                    String rid = "reasoning_" + System.nanoTime();
                    state.currentReasoningId.set(rid);
                    ReasonPhaseHandler.handle(StreamPhase.START, ctx, rid, null);
                    state.reasoningStarted.set(true);
                }
                ReasonPhaseHandler.handle(StreamPhase.DELTA, ctx, state.currentReasoningId.get(), rc);
            }
        }
        if (state.reasoningStarted.get() && text != null && !text.isEmpty()) {
            String rc = metadata != null ? (String) metadata.get("reasoningContent") : null;
            if (rc == null || rc.isEmpty()) {
                ReasonPhaseHandler.handle(StreamPhase.END, ctx, state.currentReasoningId.get(), null);
                state.reasoningStarted.set(false);
                state.currentReasoningId.set(null);
            }
        }
    }

    static void finalizeIfOpen(StreamState state, ProcessorContext ctx) {
        if (!state.reasoningStarted.get()) {
            return;
        }
        ReasonPhaseHandler.handle(StreamPhase.END, ctx, state.currentReasoningId.get(), null);
        state.reasoningStarted.set(false);
        state.currentReasoningId.set(null);
    }
}
