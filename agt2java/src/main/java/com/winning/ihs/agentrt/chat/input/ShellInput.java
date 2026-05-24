package com.winning.ihs.agentrt.chat.input;

/** ShellInput — 对应 TS PromptTypes.ShellInput */
public class ShellInput {
    public String sessionID;
    public String agent;
    public String providerID;
    public String modelID;
    public String command;

    public ShellInput() { }

    public ShellInput(String sessionID) {
        this.sessionID = sessionID;
    }

    public String getSessionID() { return this.sessionID; }

    public void setSessionID(String sessionID) { this.sessionID = sessionID; }

    public String getAgent() { return this.agent; }

    public void setAgent(String agent) { this.agent = agent; }

    public String getCommand() { return this.command; }

    public void setCommand(String command) { this.command = command; }

    public String getProviderID() { return this.providerID; }

    public void setProviderID(String providerID) { this.providerID = providerID; }

    public String getModelID() { return this.modelID; }

    public void setModelID(String modelID) { this.modelID = modelID; }
}
