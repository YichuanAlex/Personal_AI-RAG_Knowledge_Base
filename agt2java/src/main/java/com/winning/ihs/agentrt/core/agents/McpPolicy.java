package com.winning.ihs.agentrt.core.agents;

import java.util.List;
import java.util.Map;

/**
 * MCP 工具权限策略 — mirrors TS AgentInfo.mcp 1:1。
 *
 * 控制智能体对 MCP 服务器工具的访问权限。
 * allow/deny/ask 的 key 是 MCP 服务器名，value 是该服务器下的工具名列表。
 */
public class McpPolicy {

    private Map<String, List<String>> allow; // 允许的 MCP 服务器→工具列表映射
    private Map<String, List<String>> deny; // 拒绝的 MCP 服务器→工具列表映射
    private Map<String, List<String>> ask; // 需询问确认的 MCP 服务器→工具列表映射

    public McpPolicy() { }

    public Map<String, List<String>> getAllow() { return this.allow; }
    public void setAllow(Map<String, List<String>> allow) { this.allow = allow; }
    public Map<String, List<String>> getDeny() { return this.deny; }
    public void setDeny(Map<String, List<String>> deny) { this.deny = deny; }
    public Map<String, List<String>> getAsk() { return this.ask; }
    public void setAsk(Map<String, List<String>> ask) { this.ask = ask; }

    public static McpPolicyBuilder builder() { return new McpPolicyBuilder(); }
}