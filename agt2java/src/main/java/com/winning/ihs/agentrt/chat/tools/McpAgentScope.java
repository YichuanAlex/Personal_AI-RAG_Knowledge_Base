package com.winning.ihs.agentrt.chat.tools;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.asset.avatar.Avatar;
import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.agent.AgentService;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.connector.SessionConnectorPreference;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientInfo;
import com.winning.ihs.agentrt.core.mcpsdk.McpToolInfo;
import com.winning.ihs.agentrt.tools.base.ContextHolder;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** 当前智能体可见的 MCP server 范围 — 与 ConnectorService / McpToolResolver 对齐。 */
public final class McpAgentScope {

    /** 测试专用 — 覆盖 allowed servers，避免单测依赖完整 dgspace。 */
    private static volatile Set<String> testOverrideAllowedServers;

    private McpAgentScope() {
    }

    public static void setAllowedServersOverrideForTest(Set<String> servers) {
        testOverrideAllowedServers = servers == null ? null : Set.copyOf(servers);
    }

    public static void clearAllowedServersOverrideForTest() {
        testOverrideAllowedServers = null;
    }

    public static AgentInfo resolveCurrentAgent() {
        AgentInfo info = Avatar.currentInfo();
        if (info != null) {
            return info;
        }
        String agentName = ContextHolder.getAgentName();
        if (agentName == null || agentName.isBlank() || AgentService.INSTANCE == null) {
            return null;
        }
        Agent runtime = AgentService.INSTANCE.getAgent(agentName);
        return runtime != null ? runtime.info() : null;
    }

    /** bundle scope ∩ mcp 策略，再扣会话 disabled MCP。 */
    public static Set<String> allowedServers(AgentInfo agent) {
        if (testOverrideAllowedServers != null) {
            return applySessionDisabled(new HashSet<>(testOverrideAllowedServers));
        }
        Set<String> allowed = new HashSet<>(McpToolResolver.resolveAllowedServersForAgent(agent));
        return applySessionDisabled(allowed);
    }

    public static Set<String> allowedServersForCurrentAgent() {
        return allowedServers(resolveCurrentAgent());
    }

    public static boolean isServerAllowed(AgentInfo agent, String serverName) {
        return serverName != null && !serverName.isBlank() && allowedServers(agent).contains(serverName);
    }

    public static boolean isToolAllowed(AgentInfo agent, McpToolInfo tool) {
        return tool != null && isServerAllowed(agent, tool.clientName());
    }

    public static List<McpToolInfo> filterTools(AgentInfo agent, List<McpToolInfo> tools) {
        if (tools == null || tools.isEmpty()) {
            return List.of();
        }
        Set<String> allowed = allowedServers(agent);
        if (allowed.isEmpty()) {
            return List.of();
        }
        return tools.stream()
                .filter(t -> t != null && allowed.contains(t.clientName()))
                .collect(Collectors.toList());
    }

    public static List<McpClientInfo> filterClients(AgentInfo agent, List<McpClientInfo> clients) {
        if (clients == null || clients.isEmpty()) {
            return List.of();
        }
        Set<String> allowed = allowedServers(agent);
        if (allowed.isEmpty()) {
            return List.of();
        }
        return clients.stream()
                .filter(c -> c != null && c.name != null && allowed.contains(c.name))
                .collect(Collectors.toList());
    }

    public static int countToolsForAgent(AgentInfo agent) {
        Set<String> allowed = allowedServers(agent);
        if (allowed.isEmpty() || com.winning.ihs.agentrt.core.mcpsdk.McpClientService.INSTANCE == null) {
            return 0;
        }
        return com.winning.ihs.agentrt.core.mcpsdk.McpClientService.INSTANCE.countToolsForServers(allowed);
    }

    public static String deniedServerMessage(AgentInfo agent, String serverName) {
        Set<String> allowed = allowedServers(agent);
        String agentLabel = agent != null && agent.getName() != null ? agent.getName() : "current";
        if (AgentRTProp.INSTANCE.isZh()) {
            return "Error: MCP 服务器「" + serverName + "」不在智能体「" + agentLabel + "」可用范围内。"
                    + (allowed.isEmpty() ? "" : " 可用: " + String.join(", ", allowed));
        }
        return "Error: MCP server '" + serverName + "' is not available for agent '" + agentLabel + "'."
                + (allowed.isEmpty() ? "" : " Allowed: " + String.join(", ", allowed));
    }

    public static String deniedToolMessage(AgentInfo agent, String toolKey, String serverName) {
        if (AgentRTProp.INSTANCE.isZh()) {
            return deniedServerMessage(agent, serverName)
                    + " 工具 '" + toolKey + "' 属于该服务器，当前智能体不可调用。";
        }
        return deniedServerMessage(agent, serverName)
                + " Tool '" + toolKey + "' belongs to that server and cannot be invoked.";
    }

    private static Set<String> applySessionDisabled(Set<String> allowed) {
        if (allowed.isEmpty()) {
            return allowed;
        }
        String sessionId = currentSessionId();
        if (sessionId == null || sessionId.isBlank()) {
            return allowed;
        }
        Set<String> disabled = SessionConnectorPreference.getState(sessionId).disabledMcp();
        if (disabled.isEmpty()) {
            return allowed;
        }
        Set<String> filtered = new HashSet<>(allowed);
        filtered.removeAll(disabled);
        return filtered;
    }

    private static String currentSessionId() {
        String fromHolder = ContextHolder.getSessionID();
        if (fromHolder != null && !fromHolder.isBlank()) {
            return fromHolder;
        }
        return RequestCtx.currentSessionId();
    }
}
