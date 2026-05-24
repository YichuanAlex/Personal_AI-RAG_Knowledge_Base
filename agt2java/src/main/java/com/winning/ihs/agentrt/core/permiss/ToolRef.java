package com.winning.ihs.agentrt.core.permiss;

/**
 * 请求中的工具引用 — 对应 TS 端 PermissionRequest.tool。
 * 标识权限请求关联的工具调用位置。
 */
public class ToolRef {
    private String messageID;  // 关联的消息 ID
    private String callID;     // 关联的工具调用 ID

    public ToolRef() {}

    public ToolRef(String messageID, String callID) {
        this.messageID = messageID;
        this.callID = callID;
    }

    public String getMessageID() { return messageID; }
    public void setMessageID(String messageID) { this.messageID = messageID; }

    public String getCallID() { return callID; }
    public void setCallID(String callID) { this.callID = callID; }

    @Override
    public String toString() {
        return "ToolRef{messageID='" + messageID + "', callID='" + callID + "'}";
    }
}