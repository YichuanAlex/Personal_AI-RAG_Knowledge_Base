package com.winning.ihs.agentrt.chat.input;

import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.chat.loop.MessageReplacer;
import com.winning.ihs.agentrt.msg.core.ChatMessage;

import java.util.List;

/** 轮次输入类型 — 对应 TS LoopTurn RunMainTurnInput */
public class RunMainTurnInput {
    public String sessionID;
    public int step;
    public MessageInfo lastUser;
    public MessageInfo lastFinished;
    public List<ChatMessage> msgs;
    public String modelID;
    public String providerID;
    public String agentName;
    public String extraSystemPrompt;
    public MessageReplacer replacer;

    public RunMainTurnInput() { }

    public RunMainTurnInput(String sessionID) { this.sessionID = sessionID; }

    public String getSessionID() { return this.sessionID; }

    public void setSessionID(String sessionID) { this.sessionID = sessionID; }
}
