package com.winning.ihs.agentrt.chat.input;

/** CommandInput — 对应 TS PromptTypes.CommandInput */
public class CommandInput {
    public String messageID;
    public String sessionID;
    public String agent;
    public String providerID;
    public String modelID;
    public String arguments;
    public String command;
    public String variant;

    public CommandInput() { }

    public CommandInput(String messageID) {
        this.messageID = messageID;
    }

    public String getSessionID() { return this.sessionID; }

    public void setSessionID(String sessionID) { this.sessionID = sessionID; }

    public String getMessageID() { return this.messageID; }

    public void setMessageID(String messageID) { this.messageID = messageID; }

    public String getAgent() { return this.agent; }

    public void setAgent(String agent) { this.agent = agent; }

    public String getCommand() { return this.command; }

    public void setCommand(String command) { this.command = command; }

    public String getArguments() { return this.arguments; }

    public void setArguments(String arguments) { this.arguments = arguments; }

    public String getProviderID() { return this.providerID; }

    public void setProviderID(String providerID) { this.providerID = providerID; }

    public String getModelID() { return this.modelID; }

    public void setModelID(String modelID) { this.modelID = modelID; }

    public String getVariant() { return this.variant; }

    public void setVariant(String variant) { this.variant = variant; }
}
