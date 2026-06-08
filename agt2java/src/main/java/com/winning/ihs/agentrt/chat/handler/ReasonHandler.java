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
    * Handles reasoning (thinking) content lifecycle during streaming
    * Methods: handleStart(value, ctx), handleDelta(value, ctx), handleEnd(value, ctx)
    * Private: canonicalId(id), pendingEnds (static Map)
 */
public class ReasonHandler {
    private static final Logger log = LoggerFactory.getLogger(ReasonHandler.class);

    /**
        * Tracks which reasoning-end event IDs are still pending for each canonical ID
     */
    private static final Map<String, Set<String>> pendingEnds = new ConcurrentHashMap<>();

    /**
        * Strip trailing suffix from reasoning ID (e.g. "reasoning_1:delta" → "reasoning_1")
     */
    private static String canonicalId(String id) {
        int colonIndex = id.lastIndexOf(':');
        if (colonIndex >= 0) {
            return id.substring(0, colonIndex);
        }
        return id;
    }

    /**
        * Handle reasoning-start event — create or alias a ReasoningPart
     */
    public static void handleStart(String id, ProcessorContext ctx) {
        String canonical = canonicalId(id);

        // Track pending end events (
        pendingEnds.computeIfAbsent(canonical, k -> ConcurrentHashMap.newKeySet()).add(id);

        // Check if canonical already exists in reasoningMap → alias
        if (ctx.getReasoningMap().containsKey(canonical)) {
            ctx.getReasoningMap().put(id, ctx.getReasoningMap().get(canonical));
            return;
        }

        // Create new ReasoningPart (
        // 使用 text 字段，同时设置 reasoning 兼容旧代码
        // 设置 time.start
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

    }

    /**
        * Handle reasoning-delta event — append text to the reasoning part
        * 使用 text 字段，通过 emitPartUpdated 推送
        * message.part.updated 事件（替代旧的 assistant.reasoning.delta 自定义事件）
     */
    public static void handleDelta(String id, String text, ProcessorContext ctx) {
        String canonical = canonicalId(id);
        MessagePart part = ctx.getReasoningMap().getOrDefault(canonical, ctx.getReasoningMap().get(id));
        if (part == null) return;

        // Append delta text to both text and reasoning fields (
        String newText = part.getText() + text;
        part.setText(newText);
        part.setReasoning(newText);
        persistPart(part);

        // Emit message.part.updated SSE event with delta (chatmsg 兼容格式)
        ctx.emitPartUpdated(part, text);
    }

    /**
        * Handle reasoning-end event — finalize the reasoning part
        * 使用 text 字段，设置 time.end，通过 emitPartUpdated 推送
        * message.part.updated 事件（替代旧的 assistant.reasoning.end 自定义事件）
     */
    public static void handleEnd(String id, ProcessorContext ctx) {
        String canonical = canonicalId(id);
        Set<String> pending = pendingEnds.get(canonical);

        if (pending != null) {
            pending.remove(id);
            // If there are still pending end IDs, don't finalize yet (
            if (!pending.isEmpty()) return;
            pendingEnds.remove(canonical);
        }

        MessagePart part = ctx.getReasoningMap().getOrDefault(canonical, ctx.getReasoningMap().get(id));
        if (part == null) return;

        // Trim trailing whitespace (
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

        // Delete from reasoningMap (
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