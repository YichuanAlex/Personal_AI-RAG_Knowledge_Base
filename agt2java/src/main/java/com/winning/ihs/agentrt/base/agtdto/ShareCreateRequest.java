package com.winning.ihs.agentrt.base.agtdto;

/**
    * 分享创建请求 — 包含 session ID、用户 ID、消息 ID 和是否允许继续提问
 */
public class ShareCreateRequest {
    private String sessionID; // 关联的 session ID
    private String user_id; // 创建者用户 ID
    private String message_id; // 关联的消息 ID
    private Boolean allow_continue_ask; // 是否允许继续提问

    public ShareCreateRequest() { }

    public String getSessionID() { return sessionID; }
    public void setSessionID(String sessionID) { this.sessionID = sessionID; }
    public String getUser_id() { return user_id; }
    public void setUser_id(String user_id) { this.user_id = user_id; }
    public String getMessage_id() { return message_id; }
    public void setMessage_id(String message_id) { this.message_id = message_id; }
    public Boolean getAllow_continue_ask() { return allow_continue_ask; }
    public void setAllow_continue_ask(Boolean allow_continue_ask) { this.allow_continue_ask = allow_continue_ask; }
}