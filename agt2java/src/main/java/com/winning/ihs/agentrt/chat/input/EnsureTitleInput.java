package com.winning.ihs.agentrt.chat.input;

import com.winning.ihs.agentrt.msg.core.ChatMessage;

import java.util.List;

/** 输入类型 — 对应 TS EnsureTitleInput */
public class EnsureTitleInput {
    public String sessionID;
    public List<ChatMessage> history;
    public String providerID;
    public String modelID;

    public EnsureTitleInput() { }

    public EnsureTitleInput(String sessionID) {
        this.sessionID = sessionID;
    }

    public String getSessionID() { return this.sessionID; }

    public void setSessionID(String sessionID) { this.sessionID = sessionID; }
}
