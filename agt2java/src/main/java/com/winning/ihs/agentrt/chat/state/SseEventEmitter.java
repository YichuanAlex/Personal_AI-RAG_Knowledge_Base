package com.winning.ihs.agentrt.chat.state;

import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.base.model.MessageInfo;

import java.util.LinkedHashMap;
import java.util.Map;;

import com.winning.ihs.agentrt.base.model.MessagePart;

/**
    * SSE 事件发送器 — 封装 message.part.updated / message.updated / blocked 等事件的推送
    * 从 ProcessorContext.java 提取：emit()、emitPartUpdated()、emitMessageUpdated()、blocked()
 */
public class SseEventEmitter {

    private final String sessionID; // 会话 ID
    private final GlobalBus eventBus; // 全局事件总线

    public SseEventEmitter(String sessionID, GlobalBus eventBus) {
        this.sessionID = sessionID;
        this.eventBus = eventBus;
    }

    /** 发送通用 SSE 事件 */
    public void emit(String eventType, Map<String, Object> payload) {
        Map<String, Object> fullPayload = new LinkedHashMap<>(payload);
        fullPayload.put("sessionID", sessionID);
        eventBus.broadcast(eventType, fullPayload);
    }

    /**
        * 推送 message.part.updated 事件 — chatmsg 兼容格式
        * SSE data: {"type":"message.part.updated","properties":{"part":{...},"delta":"..."}}
        * @param part  完整的 Part 对象
        * @param delta 文本增量（仅 TextPart 有值）
     */
    public void emitPartUpdated(MessagePart part, String delta) {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("part", part);
        if (delta != null) {
            properties.put("delta", delta);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("type", "message.part.updated");
        data.put("properties", properties);
        eventBus.broadcast("message.part.updated", data);
    }

    /**
        * 推送 message.updated 事件 — chatmsg 兼容格式
        * SSE data: {"type":"message.updated","properties":{"info":{...}}}
        * @param info 完整的 Message Info 对象
     */
    public void emitMessageUpdated(MessageInfo info) {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("info", info);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("type", "message.updated");
        data.put("properties", properties);
        eventBus.broadcast("message.updated", data);
    }

    /**
        * 设置 blocked 状态并发送 blocked 事件
        * @param reason 阻塞原因
     */
    public void blocked(String reason) {
        emit("session.blocked", Map.of("reason", reason));
    }

    /** 推送 message.parts.cleanup 事件 — 通知前端移除已渲染的冗余文本 part */
    public void emitPartsCleanup(String messageId) {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("messageId", messageId);
        properties.put("removeTypes", java.util.List.of("text"));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("type", "message.parts.cleanup");
        data.put("properties", properties);
        eventBus.broadcast("message.parts.cleanup", data);
    }

    public String getSessionID() { return sessionID; }
    public GlobalBus getEventBus() { return eventBus; }
}