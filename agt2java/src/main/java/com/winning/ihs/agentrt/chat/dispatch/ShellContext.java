package com.winning.ihs.agentrt.chat.dispatch;

/** Shell 消息上下文 — 包含构建消息所需的所有信息 */
public class ShellContext {
    public final String sessionID;
    public final String agentName;
    public final String providerID;
    public final String modelID;
    public final long now;

    public ShellContext(String sessionID, String agentName, String providerID, String modelID, long now) {
        this.sessionID = sessionID;
        this.agentName = agentName;
        this.providerID = providerID;
        this.modelID = modelID;
        this.now = now;
    }
}
