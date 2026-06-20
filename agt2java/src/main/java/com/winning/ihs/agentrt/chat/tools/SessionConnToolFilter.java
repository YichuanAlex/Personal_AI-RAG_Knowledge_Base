package com.winning.ihs.agentrt.chat.tools;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.asset.policy.AgentResourceAllow;
import com.winning.ihs.agentrt.core.connector.SessionConnectorPreference;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.core.mcpsdk.McpToolKeys;
import com.winning.ihs.agentrt.rest.loader.RestToolKeys;
import com.winning.ihs.agentrt.rest.loader.SessionRestAuthGate;
import com.winning.ihs.agentrt.tools.db.DbQueryTool;
import com.winning.ihs.agentrt.tools.db.WorkspaceDbGate;
import org.springframework.ai.tool.ToolCallback;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 按会话连接器开关过滤（MCP server / Rest / DB）。 */
public final class SessionConnToolFilter {

    private static final Set<String> MCP_DISCOVERY_TOOLS = AgentResourceAllow.MCP_BUILTIN_BRIDGE_TOOLS;
    private static final Set<String> REST_DISCOVERY_TOOLS = AgentResourceAllow.REST_BUILTIN_BRIDGE_TOOLS;
    private static final Set<String> DB_BRIDGE_TOOLS = AgentResourceAllow.DB_BUILTIN_BRIDGE_TOOLS;

    private SessionConnToolFilter() {
    }

    public static List<ToolCallback> apply(List<ToolCallback> callbacks, Set<String> mcpServerScope) {
        String sessionId = RequestCtx.currentSessionId();
        if (sessionId == null || sessionId.isBlank()) {
            return callbacks;
        }
        SessionConnectorPreference.SessionConnectorState pref = SessionConnectorPreference.getState(sessionId);
        boolean restReady = SessionRestAuthGate.isRestAvailableForSession(sessionId);
        if (pref.disabledMcp().isEmpty() && restReady && !needsDbConnectorFilter()) {
            return callbacks;
        }
        Set<String> disabledMcp = pref.disabledMcp();
        Set<String> scope = resolveMcpServerScope(mcpServerScope, disabledMcp);
        List<ToolCallback> filtered = new ArrayList<>(callbacks.size());
        for (ToolCallback callback : callbacks) {
            if (isAllowed(callback.getToolDefinition().name(), sessionId, disabledMcp, restReady, scope)) {
                filtered.add(callback);
            }
        }
        return filtered;
    }

    private static boolean isAllowed(
            String name,
            String sessionId,
            Set<String> disabledMcp,
            boolean restReady,
            Set<String> mcpServerScope) {
        if (REST_DISCOVERY_TOOLS.contains(name) || RestToolKeys.parse(name) != null) {
            return restReady;
        }
        if (MCP_DISCOVERY_TOOLS.contains(name)) {
            return disabledMcp.isEmpty();
        }
        if (!mcpServerScope.isEmpty()) {
            String mcpServer = McpToolKeys.resolveServerName(name, mcpServerScope);
            if (!mcpServer.isEmpty() && mcpServerScope.contains(mcpServer)) {
                return !disabledMcp.contains(mcpServer);
            }
        }
        if (DB_BRIDGE_TOOLS.contains(name)) {
            return WorkspaceDbGate.isDbAvailableForSession(sessionId);
        }
        return true;
    }

    private static Set<String> resolveMcpServerScope(Set<String> agentScope, Set<String> disabledMcp) {
        if (agentScope != null && !agentScope.isEmpty()) {
            return agentScope;
        }
        if (disabledMcp.isEmpty() || McpClientService.INSTANCE == null) {
            return Set.of();
        }
        return new HashSet<>(McpClientService.INSTANCE.listClientNames());
    }

    private static boolean needsDbConnectorFilter() {
        return DbQueryTool.hasConfig() && !WorkspaceDbGate.isDbAvailableForCurrentSession();
    }
}
