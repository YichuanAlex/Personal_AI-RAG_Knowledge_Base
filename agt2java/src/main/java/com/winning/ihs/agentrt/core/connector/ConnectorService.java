package com.winning.ihs.agentrt.core.connector;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.AgentResourceAllow;
import com.winning.ihs.agentrt.core.agents.McpPolicy;
import com.winning.ihs.agentrt.core.bundle.BundleRuntime;
import com.winning.ihs.agentrt.core.bundle.BundleScopeService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientInfo;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.core.mcpsdk.McpToolKeys;
import com.winning.ihs.agentrt.rest.loader.RestConnectorCatalog;
import com.winning.ihs.agentrt.rest.loader.RestToolService;
import com.winning.ihs.agentrt.rest.loader.SessionRestAuthContext;
import com.winning.ihs.agentrt.rest.loader.SessionRestAuthGate;
import com.winning.ihs.agentrt.rest.loader.SessionRestAuthService;
import com.winning.ihs.agentrt.mcp.conn.BuiltinMcpIds;
import com.winning.ihs.agentrt.mcp.conn.McpConnectorCatalog;
import com.winning.ihs.agentrt.mcp.conn.McpConnectorProfile;
import com.winning.ihs.agentrt.mcp.conn.SessionMcpAuthContext;
import com.winning.ihs.agentrt.mcp.conn.SessionMcpAuthService;
import com.winning.ihs.agentrt.rest.model.RestConnectorProfile;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** 列出智能体/分身绑定的 MCP 与 REST 连接器，并合并会话启用状态 */
public final class ConnectorService {

    private ConnectorService() {}

    public static Map<String, Object> listForAgent(AgentInfo agent, String sessionId) {
        if (sessionId != null && !sessionId.isBlank() && WorkspaceRestService.INSTANCE != null) {
            WorkspaceRestService.INSTANCE.syncCurrentWorkspaceToSession(sessionId);
        }
        SessionConnectorPreference.SessionConnectorState pref =
                SessionConnectorPreference.getState(sessionId);
        String activeRestId = SessionConnectorPreference.getActiveRestConnectorId(sessionId);
        List<Map<String, Object>> items = new ArrayList<>();
        items.addAll(listMcpConnectors(agent, pref));
        items.addAll(listRestConnectors(agent, sessionId, activeRestId));
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("items", items);
        payload.put("count", items.size());
        payload.put("activeRestConnectorId", activeRestId);
        return payload;
    }

    private static List<Map<String, Object>> listMcpConnectors(
            AgentInfo agent,
            SessionConnectorPreference.SessionConnectorState pref) {
        if (agent == null || agent.getMcp() == null) {
            return List.of();
        }
        Set<String> candidates = collectMcpCandidates(agent);
        if (candidates.isEmpty()) {
            return List.of();
        }
        Map<String, McpClientInfo> clientByName = new LinkedHashMap<>();
        if (McpClientService.INSTANCE != null) {
            for (McpClientInfo client : McpClientService.INSTANCE.listClients()) {
                if (client != null && client.name != null) {
                    clientByName.put(client.name, client);
                }
            }
        }
        McpConnectorCatalog catalog = McpConnectorCatalog.INSTANCE;
        String sessionId = com.winning.ihs.agentrt.base.server.RequestCtx.currentSessionId();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (String server : candidates) {
            if (!isBoundMcpServer(agent, server)) {
                continue;
            }
            McpClientInfo client = clientByName.get(server);
            McpConnectorProfile profile = catalog != null
                    ? catalog.profile(server).orElse(null) : null;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("kind", "mcp");
            row.put("id", server);
            row.put("name", profile != null ? profile.name() : server);
            row.put("description", profile != null ? profile.description()
                    : (client != null && client.type != null ? client.type : "mcp"));
            row.put("status", resolveMcpStatus(server, client, sessionId));
            row.put("sessionEnabled", !pref.disabledMcp().contains(server));
            if (profile != null) {
                row.put("mcpFormType", profile.formType());
                row.put("auth", profile.defaults());
            }
            rows.add(row);
        }
        return rows;
    }

    private static List<Map<String, Object>> listRestConnectors(
            AgentInfo agent,
            String sessionId,
            String activeId) {
        if (!isRestConnectorVisible(agent)) {
            return List.of();
        }
        RestConnectorCatalog catalog = RestConnectorCatalog.INSTANCE;
        if (catalog == null || !catalog.hasConnectors()) {
            return List.of();
        }
        SessionRestAuthContext authCtx = currentAuthContext(sessionId);
        boolean sessionAuthed = authCtx != null && authCtx.hasValidAuth();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (RestConnectorProfile profile : catalog.list()) {
            boolean selected = profile.id().equals(activeId);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("kind", "rest");
            row.put("id", profile.id());
            row.put("name", profile.name());
            row.put("description", profile.loginUrl());
            row.put("status", resolveRestConnectorStatus(profile, selected, sessionAuthed, authCtx));
            row.put("sessionEnabled", selected);
            row.put("auth", restAuthMap(profile));
            rows.add(row);
        }
        return rows;
    }

    private static boolean isRestConnectorVisible(AgentInfo agent) {
        if (agent == null || "plan".equalsIgnoreCase(agent.getName())) {
            return false;
        }
        if (RestToolService.INSTANCE == null || !RestToolService.INSTANCE.isActive()) {
            return false;
        }
        return AgentResourceAllow.isRestBuiltinBridgeExempt(agent, "rest_status");
    }

    private static Map<String, Object> restAuthMap(RestConnectorProfile profile) {
        Map<String, Object> auth = new LinkedHashMap<>();
        auth.put("loginUrl", profile.loginUrl());
        auth.put("username", profile.username());
        auth.put("password", profile.password());
        auth.put("loginTimeoutMs", String.valueOf(profile.loginTimeoutMs()));
        auth.put("currentOrgId", profile.currentOrgId());
        auth.put("orgName", profile.orgName());
        auth.put("hospitalSoid", profile.hospitalSoid());
        auth.put("hospitalAreaId", profile.hospitalAreaId());
        return auth;
    }

    private static SessionRestAuthContext currentAuthContext(String sessionId) {
        WorkspaceRestService ws = WorkspaceRestService.INSTANCE;
        if (ws != null) {
            SessionRestAuthContext workspaceCtx = ws.getAuthContext(WorkspaceRestService.currentWorkspaceKey());
            if (workspaceCtx != null && workspaceCtx.hasValidAuth()) {
                return workspaceCtx;
            }
        }
        if (sessionId == null || sessionId.isBlank() || SessionRestAuthService.INSTANCE == null) {
            return null;
        }
        return SessionRestAuthService.INSTANCE.ensureFresh(sessionId);
    }

    private static String resolveRestConnectorStatus(
            RestConnectorProfile profile,
            boolean selected,
            boolean sessionAuthed,
            SessionRestAuthContext authCtx) {
        if (!selected) {
            return "unavailable";
        }
        if (sessionAuthed && authCtx != null && loginUrlMatches(profile, authCtx.getLoginUrl())) {
            return "available";
        }
        return "pending";
    }

    private static boolean loginUrlMatches(RestConnectorProfile profile, String sessionLoginUrl) {
        if (profile == null || sessionLoginUrl == null) {
            return false;
        }
        return profile.normalizedLoginUrl().equalsIgnoreCase(normalizeLoginUrl(sessionLoginUrl));
    }

    private static String normalizeLoginUrl(String loginUrl) {
        if (loginUrl == null) {
            return "";
        }
        String trimmed = loginUrl.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private static Set<String> collectMcpCandidates(AgentInfo agent) {
        Set<String> candidates = new LinkedHashSet<>();
        McpPolicy mcp = agent.getMcp();
        if (mcp.getAllow() != null) {
            candidates.addAll(mcp.getAllow().keySet());
        }
        if (mcp.getDeny() != null) {
            candidates.addAll(mcp.getDeny().keySet());
        }
        if (mcp.getAsk() != null) {
            candidates.addAll(mcp.getAsk().keySet());
        }
        candidates.remove("*");
        if (mcp.getAllow() != null && mcp.getAllow().containsKey("*")) {
            candidates.addAll(AgentRTProp.INSTANCE.getMcp().keySet());
            if (McpClientService.INSTANCE != null) {
                for (McpClientInfo client : McpClientService.INSTANCE.listClients()) {
                    if (client != null && client.name != null) {
                        candidates.add(client.name);
                    }
                }
            }
        }
        candidates.addAll(BuiltinMcpIds.ALL.stream()
                .filter(id -> AgentRTProp.INSTANCE.getMcp().containsKey(id))
                .toList());
        if (BundleScopeService.INSTANCE != null && BundleRuntime.isDgSpaceEnabled()) {
            Set<String> scoped = BundleScopeService.INSTANCE.getCurrentMcpServerNames();
            if (!scoped.isEmpty()) {
                candidates.retainAll(scoped);
            }
        }
        return candidates;
    }

    static boolean isBoundMcpServer(AgentInfo agent, String serverName) {
        if (agent == null || serverName == null || serverName.isBlank() || agent.getMcp() == null) {
            return false;
        }
        String probe = McpToolKeys.runtimePrefix(serverName) + "probe";
        return AgentResourceAllow.actionForMcpTool(agent, probe) != AgentResourceAllow.Action.DENY;
    }

    private static String resolveMcpStatus(String serverId, McpClientInfo client, String sessionId) {
        if (BuiltinMcpIds.isBuiltin(serverId)) {
            SessionMcpAuthContext ctx = SessionMcpAuthService.contextFor(serverId, sessionId);
            boolean authed = ctx != null && ctx.hasRequiredCredentials();
            if (!authed) {
                McpConnectorProfile profile = McpConnectorCatalog.INSTANCE != null
                        ? McpConnectorCatalog.INSTANCE.profile(serverId).orElse(null) : null;
                if (profile != null && profile.defaults() != null && hasRequiredDefaults(serverId, profile.defaults())) {
                    authed = true;
                }
            }
            String base = resolveMcpStatus(client);
            if ("available".equals(base) && !authed) {
                return "pending";
            }
            return base;
        }
        return resolveMcpStatus(client);
    }

    private static boolean hasRequiredDefaults(String serverId, Map<String, String> defaults) {
        SessionMcpAuthContext probe = new SessionMcpAuthContext(serverId, defaults, 0);
        return probe.hasRequiredCredentials();
    }

    private static String resolveMcpStatus(McpClientInfo client) {
        if (client == null || client.status == null) {
            return "unknown";
        }
        String status = client.status.toLowerCase(Locale.ROOT);
        if ("connected".equals(status)) {
            return "available";
        }
        if (status.contains("connect") || "reconnecting".equals(status)) {
            return "pending";
        }
        if ("failed".equals(status) || "disconnected".equals(status) || "disabled".equals(status)) {
            return "unavailable";
        }
        return "unknown";
    }
}
