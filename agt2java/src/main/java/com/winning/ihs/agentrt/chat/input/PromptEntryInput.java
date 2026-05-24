package com.winning.ihs.agentrt.chat.input;

import java.util.List;

/** Prompt 入口输入 — 对应 TS PromptEntry PromptInput */
public class PromptEntryInput {
    public String sessionID;
    public String userContent;
    public String agentName;
    public String modelID;
    public String providerID;
    public boolean noReply;
    public List<String> tools;
    public String shellCommand;
    public String shellWorkingDir;

    public PromptEntryInput() { }

    public PromptEntryInput(String sessionID) {
        this.sessionID = sessionID;
    }

    public String getSessionID() { return this.sessionID; }

    public void setSessionID(String sessionID) { this.sessionID = sessionID; }
}
