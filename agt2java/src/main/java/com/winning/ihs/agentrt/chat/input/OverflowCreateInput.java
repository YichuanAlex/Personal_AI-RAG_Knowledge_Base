package com.winning.ihs.agentrt.chat.input;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.msg.core.ChatMessage;

import java.util.List;

/** 溢出刷写+创建输入类型 — 对应 TS LoopCompaction RunOverflowFlushAndCreateInput */
public class OverflowCreateInput {
    public String sessionID;
    public MessageInfo lastUser;
    public MessageInfo lastFinished;
    public String modelID;
    public String providerID;
    public List<ChatMessage> msgs;

    public OverflowCreateInput() { }

    public OverflowCreateInput(String sessionID) { this.sessionID = sessionID; }

    public String getSessionID() { return this.sessionID; }

    public void setSessionID(String sessionID) { this.sessionID = sessionID; }

    public MessageInfo getLastUser() { return this.lastUser; }

    public void setLastUser(MessageInfo lastUser) { this.lastUser = lastUser; }

    public MessageInfo getLastFinished() { return this.lastFinished; }

    public void setLastFinished(MessageInfo lastFinished) { this.lastFinished = lastFinished; }

    public String getModelID() { return this.modelID; }

    public void setModelID(String modelID) { this.modelID = modelID; }

    public String getProviderID() { return this.providerID; }

    public void setProviderID(String providerID) { this.providerID = providerID; }

    public List<ChatMessage> getMsgs() { return this.msgs; }

    public void setMsgs(List<ChatMessage> msgs) { this.msgs = msgs; }
}
