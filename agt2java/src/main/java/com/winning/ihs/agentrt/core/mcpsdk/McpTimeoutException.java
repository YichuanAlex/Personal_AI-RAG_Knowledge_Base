package com.winning.ihs.agentrt.core.mcpsdk;

/**
    * MCP 工具调用超时异常 — 区别于连接级错误
    * 超时不触发 onDisconnect 重连（超时≠断连，可能只是工具执行慢）
 */
public class McpTimeoutException extends RuntimeException {

    private final String serverName;  // 超时发生的 MCP Server 名称
    private final String toolName;    // 超时的工具名称
    private final int timeoutMs;      // 超时阈值（毫秒）

    public McpTimeoutException(String serverName, String toolName, int timeoutMs) {
        super("MCP tool call timed out: server=" + serverName
                + ", tool=" + toolName + ", timeout=" + timeoutMs + "ms");
        this.serverName = serverName;
        this.toolName = toolName;
        this.timeoutMs = timeoutMs;
    }

    public String getServerName() { return serverName; }
    public String getToolName() { return toolName; }
    public int getTimeoutMs() { return timeoutMs; }
}
