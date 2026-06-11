package com.winning.ihs.agentrt.core.interact;

import com.winning.ihs.agentrt.base.utils.Identifier;
import java.util.Map;

/**
 * 交互请求数据结构 — 统一 question / surface 两种交互类型。
 * 对应 TS InteractRequest.ts 1:1。
 */
public class InteractRequest {
    private String requestID;                  // 请求唯一标识
    private String sessionID;                  // 所属会话 ID
    private String type;                       // 交互类型："question" | "surface"
    private String surfaceId;                  // 表面交互标识（用于 plan-enter/plan-exit 等）
    private Map<String, Object> payload;       // 请求载荷数据
    private ToolContext toolContext;            // 工具调用上下文（包含消息 ID 和调用 ID）
    private String status;                     // 请求状态："pending" | "replied" | "rejected" | "timed_out"
    private Map<String, Object> replyData;     // 用户回复数据
    private long createdAt;                    // 创建时间戳
    private Long timeoutAt;                    // 超时时间戳
    private Long repliedAt;                    // 回复时间戳

    /** 工具调用上下文 — 关联到具体消息中的工具调用片段 */
    public static class ToolContext {
        private String messageID;               // 关联的消息 ID
        private String callID;                  // 工具调用 ID

        public ToolContext() {}
        public ToolContext(String messageID, String callID) {
            this.messageID = messageID;
            this.callID = callID;
        }
        public String getMessageID() { return messageID; }
        public void setMessageID(String messageID) { this.messageID = messageID; }
        public String getCallID() { return callID; }
        public void setCallID(String callID) { this.callID = callID; }
    }

    public static InteractRequest create(String sessionID, String type, Map<String, Object> payload,
                                          ToolContext toolContext, String surfaceId) {
        InteractRequest req = new InteractRequest();
        req.requestID = Identifier.ascending(type.equals("question") ? "question" : "surface");
        req.sessionID = sessionID;
        req.type = type;
        req.surfaceId = surfaceId;
        req.payload = payload;
        req.toolContext = toolContext;
        req.status = "pending";
        req.createdAt = System.currentTimeMillis();
        return req;
    }

    // Getter/Setter 方法
    public String getRequestID() { return requestID; }
    public void setRequestID(String requestID) { this.requestID = requestID; }
    public String getSessionID() { return sessionID; }
    public void setSessionID(String sessionID) { this.sessionID = sessionID; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getSurfaceId() { return surfaceId; }
    public void setSurfaceId(String surfaceId) { this.surfaceId = surfaceId; }
    public Map<String, Object> getPayload() { return payload; }
    public void setPayload(Map<String, Object> payload) { this.payload = payload; }
    public ToolContext getToolContext() { return toolContext; }
    public void setToolContext(ToolContext toolContext) { this.toolContext = toolContext; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Map<String, Object> getReplyData() { return replyData; }
    public void setReplyData(Map<String, Object> replyData) { this.replyData = replyData; }
    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }
    public Long getTimeoutAt() { return timeoutAt; }
    public void setTimeoutAt(Long timeoutAt) { this.timeoutAt = timeoutAt; }
    public Long getRepliedAt() { return repliedAt; }
    public void setRepliedAt(Long repliedAt) { this.repliedAt = repliedAt; }
}