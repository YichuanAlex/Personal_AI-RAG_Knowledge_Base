package com.winning.ihs.agentrt.chat.input;

import java.util.List;

/** 用户消息创建输入类型 — 对应 TS CreateUserMessage.CreateUserMessageInput */
public class CreateUserMessageInput {
    public String sessionID;
    public String content;
    public String agentName;
    public String modelID;
    public String providerID;
    public List<String> tools;

    public CreateUserMessageInput() { }

    public CreateUserMessageInput(String sessionID) {
        this.sessionID = sessionID;
    }

    public String getSessionID() { return this.sessionID; }

    public void setSessionID(String sessionID) { this.sessionID = sessionID; }

    public String getContent() { return content; }

    public void setContent(String content) { this.content = content; }

    public String getAgentName() { return agentName; }

    public void setAgentName(String agentName) { this.agentName = agentName; }

    public String getModelID() { return modelID; }

    public void setModelID(String modelID) { this.modelID = modelID; }

    public String getProviderID() { return providerID; }

    public void setProviderID(String providerID) { this.providerID = providerID; }

    public List<String> getTools() { return tools; }

    public void setTools(List<String> tools) { this.tools = tools; }
}
