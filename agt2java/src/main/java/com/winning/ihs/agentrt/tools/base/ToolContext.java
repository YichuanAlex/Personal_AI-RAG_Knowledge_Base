package com.winning.ihs.agentrt.tools.base;

import java.util.List;;
import com.winning.ihs.agentrt.msg.core.ChatMessage;


/** 工具运行时调用上下文 — 对应 TS Tool.Context */
public class ToolContext {
    private String sessionID; // 会话 ID
    private String messageID; // 消息 ID
    private String agentName; // Agent 名称
    private String directory; // 工作目录
    private String userId; // 用户 ID
    private List<ChatMessage> messages; // 消息列表

    public ToolContext() {}

    public ToolContext(String sessionID, String messageID, String agentName, String directory, String userId, List<ChatMessage> messages) {
        this.sessionID = sessionID;
        this.messageID = messageID;
        this.agentName = agentName;
        this.directory = directory;
        this.userId = userId;
        this.messages = messages;
    }

    public String getSessionID() { return sessionID; }
    public void setSessionID(String sessionID) { this.sessionID = sessionID; }
    public String getMessageID() { return messageID; }
    public void setMessageID(String messageID) { this.messageID = messageID; }
    public String getAgentName() { return agentName; }
    public void setAgentName(String agentName) { this.agentName = agentName; }
    public String getDirectory() { return directory; }
    public void setDirectory(String directory) { this.directory = directory; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public List<ChatMessage> getMessages() { return messages; }
    public void setMessages(List<ChatMessage> messages) { this.messages = messages; }

    public static ContextBuilder builder() { return new ContextBuilder(); }

    public static class ContextBuilder {
        private String sessionID;
        private String messageID;
        private String agentName;
        private String directory;
        private String userId;
        private List<ChatMessage> messages;

        public ContextBuilder sessionID(String sessionID) { this.sessionID = sessionID; return this; }
        public ContextBuilder messageID(String messageID) { this.messageID = messageID; return this; }
        public ContextBuilder agentName(String agentName) { this.agentName = agentName; return this; }
        public ContextBuilder directory(String directory) { this.directory = directory; return this; }
        public ContextBuilder userId(String userId) { this.userId = userId; return this; }
        public ContextBuilder messages(List<ChatMessage> messages) { this.messages = messages; return this; }
        public ToolContext build() {
            return new ToolContext(sessionID, messageID, agentName, directory, userId, messages);
        }
    }
}