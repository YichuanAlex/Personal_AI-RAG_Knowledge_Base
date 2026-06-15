package com.winning.ihs.agentrt.chat.handler;

import com.winning.ihs.agentrt.base.model.MessagePart;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 标记「用户已提交 await_surface / ask_question 后，下一段 text 为表单后正文」。
 * 供 {@link TextSegmentMarking} 强制写入 {@code metadata.segment=response}，
 * 避免 chatmsg 将其回落到表单前的过程区。
 */
public final class PostSurfaceReplyContext {

    /** 与 segment 并列写入 metadata，供流式封存路径识别 */
    public static final String METADATA_FLAG = "afterSurfaceInteract";

    private static final ConcurrentHashMap<String, Long> PENDING_BY_SESSION = new ConcurrentHashMap<>();

    private PostSurfaceReplyContext() {
    }

    /** 交互回复已落库、即将 resume 主循环前调用 */
    public static void markPending(String sessionId, long interactCompletedAt) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        PENDING_BY_SESSION.put(sessionId, interactCompletedAt);
    }

    public static boolean isPending(String sessionId) {
        return sessionId != null && PENDING_BY_SESSION.containsKey(sessionId);
    }

    /** 消费 pending 标记并返回交互完成时间戳（毫秒），无则 null */
    public static Long consumePending(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return null;
        }
        return PENDING_BY_SESSION.remove(sessionId);
    }

    public static void clear(String sessionId) {
        if (sessionId != null) {
            PENDING_BY_SESSION.remove(sessionId);
        }
    }

    public static boolean isAfterSurfaceInteractPart(MessagePart part) {
        if (part == null || part.getMetadata() == null) {
            return false;
        }
        Object flag = part.getMetadata().get(METADATA_FLAG);
        return Boolean.TRUE.equals(flag) || "true".equals(String.valueOf(flag));
    }

    public static void tagAfterSurfaceInteract(MessagePart part, long interactCompletedAt) {
        if (part == null) {
            return;
        }
        Map<String, Object> meta = part.getMetadata();
        Map<String, Object> next = meta == null ? new java.util.LinkedHashMap<>() : new java.util.LinkedHashMap<>(meta);
        next.put(METADATA_FLAG, true);
        next.put("interactCompletedAt", interactCompletedAt);
        part.setMetadata(next);
        TextSegmentMarking.mark(part, TextSegmentMarking.RESPONSE);
    }

    /** 流式结束或封存时解析 segment：表单后正文优先 response */
    public static String resolveStreamSegment(MessagePart part, boolean aborted, boolean hasToolCallsInStep) {
        if (aborted) {
            return TextSegmentMarking.TRANSITION;
        }
        if (isAfterSurfaceInteractPart(part)) {
            return TextSegmentMarking.RESPONSE;
        }
        return hasToolCallsInStep ? TextSegmentMarking.TRANSITION : TextSegmentMarking.RESPONSE;
    }
}
