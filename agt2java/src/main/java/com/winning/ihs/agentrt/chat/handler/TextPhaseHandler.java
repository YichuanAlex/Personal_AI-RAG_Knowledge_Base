package com.winning.ihs.agentrt.chat.handler;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.utils.Identifier;
import com.winning.ihs.agentrt.chat.state.ProcessorContext;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

import java.util.concurrent.atomic.AtomicReference;

/**
    * text 的统一阶段处理器（START/DELTA/END）
 */
final class TextPhaseHandler {

    private TextPhaseHandler() {}

    static void handle(StreamPhase phase,
                       ProcessorContext ctx,
                       AtomicReference<MessagePart> currentTextPartRef,
                       String fullText,
                       String delta,
                       boolean appendToAssistantParts) {
        switch (phase) {
            case START -> handleStart(ctx, currentTextPartRef);
            case DELTA -> handleDelta(ctx, currentTextPartRef, fullText, delta);
            case END -> handleEnd(ctx, currentTextPartRef, appendToAssistantParts);
        }
    }

    private static void handleStart(ProcessorContext ctx, AtomicReference<MessagePart> currentTextPartRef) {
        if (currentTextPartRef.get() != null) {
            return;
        }
        Long interactCompletedAt = PostSurfaceReplyContext.consumePending(ctx.getSessionID());
        long startTime = interactCompletedAt != null
                ? Math.max(System.currentTimeMillis(), interactCompletedAt + 1L)
                : System.currentTimeMillis();
        MessagePart part = MessagePart.builder().type(MsgPartType.TEXT)
                .id(Identifier.ascending("part")).sessionID(ctx.getSessionID())
                .messageID(ctx.getAssistantMessage().getInfo().getId())
                .text("").startTime(startTime).build();
        if (interactCompletedAt != null) {
            // 表单/问答提交后的首段 text：稳定进回复区，startTime 晚于交互完成时间
            PostSurfaceReplyContext.tagAfterSurfaceInteract(part, interactCompletedAt);
        } else {
            // 流式首包尚无法区分过渡/正文：先标 response；若随后出现 tool 则由 flushBeforeTools 降回 transition
            TextSegmentMarking.mark(part, TextSegmentMarking.RESPONSE);
        }
        currentTextPartRef.set(part);
        ctx.recordFirstChunkIfNeeded("text");
        // 在首字 DELTA 之前推送空 part + segment，供前端提前路由
        persistPart(part);
        ctx.emitPartUpdated(part, null);
    }

    private static void handleDelta(ProcessorContext ctx,
                                    AtomicReference<MessagePart> currentTextPartRef,
                                    String fullText,
                                    String delta) {
        MessagePart part = currentTextPartRef.get();
        if (part == null) {
            return;
        }
        part.setText(fullText != null ? fullText : "");
        persistPart(part);
        ctx.emitPartUpdated(part, delta);
    }

    private static void handleEnd(ProcessorContext ctx,
                                  AtomicReference<MessagePart> currentTextPartRef,
                                  boolean appendToAssistantParts) {
        MessagePart part = currentTextPartRef.get();
        if (part == null) {
            return;
        }
        String raw = part.getText();
        if (raw == null || raw.isBlank()) {
            currentTextPartRef.set(null);
            return;
        }
        String trimmed = raw.stripTrailing();
        if (trimmed.isEmpty()) {
            currentTextPartRef.set(null);
            return;
        }
        part.setText(trimmed);
        part.setEndTime(System.currentTimeMillis());
        persistPart(part);
        ctx.emitPartUpdated(part, null);
        if (appendToAssistantParts && !ctx.getAssistantMessage().getParts().contains(part)) {
            ctx.getAssistantMessage().getParts().add(part);
        }
        currentTextPartRef.set(null);
    }

    private static void persistPart(MessagePart part) {
        if (part == null || MessageService.INSTANCE == null) {
            return;
        }
        MessageService.INSTANCE.updatePart(part);
    }
}
