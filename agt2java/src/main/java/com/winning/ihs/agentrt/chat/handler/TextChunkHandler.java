package com.winning.ihs.agentrt.chat.handler;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.chat.state.ProcessorContext;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
    * 处理流式文本生命周期（start/delta/end）以及 text->tool 切换时的封存
 */
final class TextChunkHandler {

    private TextChunkHandler() {}

    static void handleChunk(String text, ProcessorContext ctx,
                            StringBuilder textAccumulator, AtomicBoolean textStartedRef,
                            AtomicReference<MessagePart> currentTextPartRef) {
        if (text == null || text.isEmpty()) {
            return;
        }
        if (!textStartedRef.get()) {
            textStartedRef.set(true);
            TextPhaseHandler.handle(StreamPhase.START, ctx, currentTextPartRef, null, null, false);
        }
        textAccumulator.append(text);
        TextPhaseHandler.handle(StreamPhase.DELTA, ctx, currentTextPartRef, textAccumulator.toString(), text, false);
    }

    static void flushBeforeTools(ProcessorContext ctx,
                                 AtomicReference<MessagePart> currentTextPartRef,
                                 StringBuilder textAccumulator) {
        flushBeforeTools(ctx, currentTextPartRef, textAccumulator, null);
    }

    static void flushBeforeTools(ProcessorContext ctx,
                                 AtomicReference<MessagePart> currentTextPartRef,
                                 StringBuilder textAccumulator,
                                 String upcomingToolName) {
        MessagePart part = currentTextPartRef.get();
        boolean keepAsResponse = isOrchestrationMetaTool(upcomingToolName);
        if (part != null && !keepAsResponse && !PostSurfaceReplyContext.isAfterSurfaceInteractPart(part)) {
            TextSegmentMarking.mark(part, TextSegmentMarking.TRANSITION);
            if (MessageService.INSTANCE != null) {
                MessageService.INSTANCE.updatePart(part);
            }
            ctx.emitPartUpdated(part, null);
        }
        TextPhaseHandler.handle(StreamPhase.END, ctx, currentTextPartRef, null, null, true);
        currentTextPartRef.set(null);
        textAccumulator.setLength(0);
    }

    /** 主持/队列类工具前的正文视为正式发言，不进过程区 transition */
    private static boolean isOrchestrationMetaTool(String toolName) {
        if (toolName == null || toolName.isBlank()) return false;
        String base = toolName;
        int lt = toolName.indexOf('<');
        if (lt > 0) base = toolName.substring(0, lt);
        return "relay_queue".equals(base);
    }
}
