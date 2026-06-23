package com.winning.ihs.agentrt.chat.handler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.chat.state.ProcessorContext;

import com.winning.ihs.agentrt.base.utils.Identifier;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;


/**
 * Handles reasoning (thinking) content lifecycle during streaming.
 * Mirrors TS ReasoningHandler.ts 1:1.
 *
 * Methods: handleStart(value, ctx), handleDelta(value, ctx), handleEnd(value, ctx)
 * Private: canonicalId(id), pendingEnds (static Map)
 */
public class ReasonHandler {
    private static final Logger log = LoggerFactory.getLogger(ReasonHandler.class);

    /**
     * Tracks which reasoning-end event IDs are still pending for each canonical ID.
     * Mirrors TS ReasoningHandler.pendingEnds (class-level static Map).
     */
    private static final Map<String, Set<String>> pendingEnds = new ConcurrentHashMap<>();

    /**
     * Strip trailing suffix from reasoning ID (e.g. "reasoning_1:delta" → "reasoning_1").
     * Mirrors TS ReasoningHandler.canonicalId(id).
     */
    private static String canonicalId(String id) {
        int colonIndex = id.lastIndexOf(':');
        if (colonIndex >= 0) {
            return id.substring(0, colonIndex);
        }
        return id;
    }

    /**
     * Handle reasoning-start event — create or alias a ReasoningPart.
     * Mirrors TS ReasoningHandler.handleStart(value, ctx).
     */
    public static void handleStart(String id, ProcessorContext ctx) {
        String canonical = canonicalId(id);

        // Track pending end events (mirrors TS pendingEnds.get(canonical).add(value.id))
        pendingEnds.computeIfAbsent(canonical, k -> ConcurrentHashMap.newKeySet()).add(id);

        // Check if canonical already exists in reasoningMap → alias
        if (ctx.getReasoningMap().containsKey(canonical)) {
            ctx.getReasoningMap().put(id, ctx.getReasoningMap().get(canonical));
            return;
        }

        // Create new ReasoningPart (mirrors TS)
        // 使用 text 字段（对齐 TS SDK ReasoningPart.text），同时设置 reasoning 兼容旧代码
        // 设置 time.start 对齐 TS SDK time: { start, end? }
        long now = System.currentTimeMillis();
        MessagePart reasoningPart = MessagePart.builder()
                .type(MsgPartType.REASONING)
                .id(Identifier.ascending("part"))
                .sessionID(ctx.getAssistantMessage().getInfo().getSessionId())
                .messageID(ctx.getAssistantMessage().getInfo().getId())
                .text("")
                .reasoning("")
                .reasoningId(canonical)
                .startTime(now)
                .build();

        ctx.getReasoningMap().put(canonical, reasoningPart);
        ctx.getReasoningMap().put(id, reasoningPart);
        ctx.recordFirstChunkIfNeeded("reasoning");

        // NOTE: 对齐 TS ReasoningHandler.handleStart — 不在此处 emit，等 handleDelta 有文本内容时再 emit
    }

    /**
     * Handle reasoning-delta event — append text to the reasoning part.
     * Mirrors TS ReasoningHandler.handleDelta(value, ctx).
     *
     * 使用 text 字段（对齐 TS SDK ReasoningPart.text），通过 emitPartUpdated 推送
     * message.part.updated 事件（替代旧的 assistant.reasoning.delta 自定义事件）。
     */
    public static void handleDelta(String id, String text, ProcessorContext ctx) {
        String canonical = canonicalId(id);
        MessagePart part = ctx.getReasoningMap().getOrDefault(canonical, ctx.getReasoningMap().get(id));
        if (part == null) return;

        // Append delta text to both text and reasoning fields (mirrors TS part.text += value.text)
        String newText = part.getText() + text;
        part.setText(newText);
        part.setReasoning(newText);
        persistPart(part);

        // Emit message.part.updated SSE event with delta (chatmsg 兼容格式)
        ctx.emitPartUpdated(part, text);
    }

    /**
     * Handle reasoning-end event — finalize the reasoning part.
     * Mirrors TS ReasoningHandler.handleEnd(value, ctx).
     *
     * 使用 text 字段（对齐 TS SDK），设置 time.end，通过 emitPartUpdated 推送
     * message.part.updated 事件（替代旧的 assistant.reasoning.end 自定义事件）。
     */
    public static void handleEnd(String id, ProcessorContext ctx) {
        String canonical = canonicalId(id);
        Set<String> pending = pendingEnds.get(canonical);

        if (pending != null) {
            pending.remove(id);
            // If there are still pending end IDs, don't finalize yet (mirrors TS)
            if (!pending.isEmpty()) return;
            pendingEnds.remove(canonical);
        }

        MessagePart part = ctx.getReasoningMap().getOrDefault(canonical, ctx.getReasoningMap().get(id));
        if (part == null) return;

        // Trim trailing whitespace (mirrors TS part.text = part.text.trimEnd())
        String trimmed = part.getText().trim();
        if (!trimmed.isEmpty()) {
            part.setText(trimmed);
            part.setReasoning(trimmed);
            part.setEndTime(System.currentTimeMillis());

            // Add to assistant message parts
            ctx.getAssistantMessage().getParts().add(part);
            persistPart(part);

            // Emit message.part.updated SSE event (chatmsg 兼容格式)
            ctx.emitPartUpdated(part, null);
        }

        // Delete from reasoningMap (mirrors TS)
        ctx.getReasoningMap().remove(canonical);
        ctx.getReasoningMap().remove(id);
    }

    private static void persistPart(MessagePart part) {
        if (part == null || MessageService.INSTANCE == null) {
            return;
        }
        MessageService.INSTANCE.updatePart(part);
    }
}