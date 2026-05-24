package com.winning.ihs.agentrt.sess.flow;

/**
 * Revert input parameters — mirrors TS SessionRevert.RevertInput.
 */
// 回退操作输入参数，对应 TS 侧的 SessionRevert.RevertInput
public class RevertInput {
    private String sessionID; // 所属会话标识
    private String messageID; // 回退目标消息标识
    private String partID; // 回退目标分片标识

    public RevertInput() { }

    public RevertInput(String sessionID, String messageID, String partID) {
        this.sessionID = sessionID;
        this.messageID = messageID;
        this.partID = partID;
    }

    public String getSessionID() { return this.sessionID; }
    public void setSessionID(String sessionID) { this.sessionID = sessionID; }
    public String getMessageID() { return this.messageID; }
    public void setMessageID(String messageID) { this.messageID = messageID; }
    public String getPartID() { return this.partID; }
    public void setPartID(String partID) { this.partID = partID; }
}