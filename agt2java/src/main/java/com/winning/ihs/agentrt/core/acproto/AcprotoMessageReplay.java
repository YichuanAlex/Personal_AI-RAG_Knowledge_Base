package com.winning.ihs.agentrt.core.acproto;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.server.SseEventBus;

import java.util.List;
import java.util.Map;;
import com.winning.ihs.agentrt.base.model.MessagePart;


/**
 * Message replay for ACP — mirrors TS agent/acproto/AcprotoMessageReplay.ts.
 * Replays historical message parts via SSE for reconnecting clients.
 */
public class AcprotoMessageReplay {
    private static final Logger log = LoggerFactory.getLogger(AcprotoMessageReplay.class);

    private final SseEventBus sseEventBus; // SSE 事件总线，用于重播消息

    public AcprotoMessageReplay(SseEventBus sseEventBus) {
        this.sseEventBus = sseEventBus;
    }

    /** 通过 SSE 重播指定会话的所有消息部分
     * @param sessionId 会话ID
     * @param parts 要重播的消息部分列表 */
    public void replay(String sessionId, List<MessagePart> parts) {
        log.info("Replaying {} parts for session {}", parts.size(), sessionId);
        for (MessagePart part : parts) {
            sseEventBus.broadcast("message.part", part);
        }
    }

    /** 从指定的消息部分ID开始重播
     * @param sessionId 会话ID
     * @param fromPartId 起始部分ID */
    public void replayFrom(String sessionId, String fromPartId) {
        log.info("Replaying from part {} for session {}", fromPartId, sessionId);
        // 完整实现中，此处将从存储加载从指定部分ID开始的消息并通过 SSE 重播
        sseEventBus.broadcast("message.replay.start", Map.of(
                "sessionId", sessionId,
                "fromPartId", fromPartId
        ));
    }

}