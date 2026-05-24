package com.winning.ihs.agentrt.core.acproto;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.server.SseEventBus;
import java.util.Map;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

/**
 * Message part sender for ACP — mirrors TS agent/acproto/AcprotoMessagePartSender.ts.
 * Broadcasts message parts and errors via the SSE event bus.
 */
public class AcprotoMessagePartSender {
    private static final Logger log = LoggerFactory.getLogger(AcprotoMessagePartSender.class);

    private final SseEventBus sseEventBus; // SSE 事件总线，用于广播消息

    public AcprotoMessagePartSender(SseEventBus sseEventBus) {
        this.sseEventBus = sseEventBus;
    }

    /** 向指定会话的所有 SSE 客户端发送消息部分
     * @param sessionId 会话ID
     * @param part 要广播的消息部分 */
    public void sendPart(String sessionId, MessagePart part) {
        log.debug("Sending part to session {}: type={}", sessionId, part.getType());
        sseEventBus.broadcast("message.part", part);
    }

    /** 向指定会话的所有 SSE 客户端发送错误消息
     * @param sessionId 会话ID
     * @param error 错误消息 */
    public void sendError(String sessionId, String error) {
        log.warn("Sending error to session {}: {}", sessionId, error);
        MessagePart errorPart = MessagePart.builder()
                .type(MsgPartType.TEXT)
                .id("err_" + System.nanoTime())
                .sessionID(sessionId)
                .text("[ERROR] " + error)
                .build();
        sseEventBus.broadcast("message.error", errorPart);
    }

}