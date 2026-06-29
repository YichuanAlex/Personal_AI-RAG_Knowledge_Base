package com.winning.ihs.agentrt.core.connect;

import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.avatar.Avatar;
import com.winning.ihs.agentrt.asset.bundle.McpResource;
import com.winning.ihs.agentrt.asset.bundle.RuntimeAssetsLoader;
import com.winning.ihs.agentrt.asset.policy.AgentResourceAllow;
import com.winning.ihs.agentrt.asset.policy.McpPolicy;
import com.winning.ihs.agentrt.asset.space.DgspaceService;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientInfo;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.rest.loader.RestConnectorCatalog;
import com.winning.ihs.agentrt.rest.loader.RestToolService;
import com.winning.ihs.agentrt.rest.loader.SessionRestAuthContext;
import com.winning.ihs.agentrt.rest.loader.SessionRestAuthService;
import com.winning.ihs.agentrt.mcp.conn.BuiltinMcpIds;
import com.winning.ihs.agentrt.mcp.conn.McpConnectorCatalog;
import com.winning.ihs.agentrt.mcp.conn.McpConnectorProfile;
import com.winning.ihs.agentrt.mcp.conn.SessionMcpAuthContext;
import com.winning.ihs.agentrt.mcp.conn.SessionMcpAuthService;
import com.winning.ihs.agentrt.rest.model.RestConnectorProfile;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** 列出智能体/分身绑定的 MCP 与 REST 连接器，并合并会话启用状态 */
public final class ConnectorService {

    private ConnectorService() {}

    public static Map<String, Object> listForAgent(AgentInfo agentInfo, String sessionId) {
        // 列出连接器前先触发该 scope 的 MCP 注册+连接，避免必须先发消息才看到真实状态
        RuntimeAssetsLoader.ensureScopeMcpsConnectedFor(agentInfo);
        Agent agent = agentInfo != null ? Agent.of(agentInfo) : null;
        return listForAgent(agent, sessionId);
    }

    public static Map<String, Object> listForAgent(Agent agent, String sessionId) {
        AgentInfo agentInfo = agent != null ? agent.info() : null;
        if (sessionId != null && !sessionId.isBlank() && WorkspaceRestService.INSTANCE != null) {
            WorkspaceRestService.INSTANCE.syncCurrentWorkspaceToSession(sessionId);
        }
        SessionConnectorPreference.SessionConnectorState pref =
                SessionConnectorPreference.getState(sessionId);
        String activeRestId = SessionConnectorPreference.getActiveRestConnectorId(sessionId);
        List<Map<String, Object>> items = new ArrayList<>();
        items.addAll(listMcpConnectors(agentInfo, pref));
        items.addAll(listRestConnectors(agentInfo, sessionId, activeRestId));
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
        Map<String, McpResource> resourceMap = resolveAgentMcpResourceMap(agent);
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
            McpResource resource = resourceMap.get(server);
            McpConnectorProfile profile = catalog != null
                    ? catalog.profile(server, resource != null ? resource.config() : null).orElse(null) : null;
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
        // 按来源 bundleId 分层排序：自有/席位(agent) → 群组(group) → 分身专属(doppel-avatar)
        // → 个人共享(doppel-shared) → 系统内置(system/其它)；同层内按 id 稳定排序
        rows.sort(Comparator
                .comparingInt((Map<String, Object> r) -> scopeRank(resourceMap.getOrDefault((String) r.get("id"), EMPTY_MCP).bundleId()))
                .thenComparing(r -> String.valueOf(r.get("id")), Comparator.naturalOrder()));
        return rows;
    }

    private static final McpResource EMPTY_MCP = new McpResource("", null, "", 0);

    /** 当前 scope 内每个 MCP 名 → McpResource（含 config + bundleId，来自 Avatar.assetsFor）。 */
    private static Map<String, McpResource> resolveAgentMcpResourceMap(AgentInfo agent) {
        if (!DgspaceService.isEnabled() || agent == null) {
            return Map.of();
        }
        Map<String, McpResource> map = new LinkedHashMap<>();
        for (McpResource r : Avatar.assetsFor(agent).mcps()) {
            map.putIfAbsent(r.name(), r);
        }
        return map;
    }

    /** 连接器显示层级：数字越小越靠前。 */
    private static int scopeRank(String bundleId) {
        if (bundleId == null || bundleId.isBlank()) {
            return 5;
        }
        if (bundleId.startsWith("agent-")) {
            return 1;
        }
        if (bundleId.startsWith("group-")) {
            return 2;
        }
        if (bundleId.startsWith("doppel-avatar-")) {
            return 3;
        }
        if (bundleId.startsWith("doppel-shared-")) {
            return 4;
        }
        return 5;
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
        Set<String> scoped = resolveAgentMcpScope(agent);
        Set<String> candidates = new LinkedHashSet<>();
        McpPolicy mcp = agent.getMcp();
        boolean wildcardAllow = mcp.getAllow() != null && mcp.getAllow().contains("*");
        if (wildcardAllow) {
            candidates.addAll(scoped);
        } else {
            if (mcp.getAllow() != null) {
                candidates.addAll(mcp.getAllow());
            }
            if (mcp.getDeny() != null) {
                candidates.addAll(mcp.getDeny());
            }
            if (mcp.getAsk() != null) {
                candidates.addAll(mcp.getAsk());
            }
            if (!scoped.isEmpty()) {
                candidates.retainAll(scoped);
            }
        }
        candidates.remove("*");
        return candidates;
    }

    private static Set<String> resolveAgentMcpScope(AgentInfo agent) {
        if (!DgspaceService.isEnabled() || agent == null) {
            return Set.of();
        }
        return Avatar.assetsFor(agent).mcpServerNames();
    }

    static boolean isBoundMcpServer(AgentInfo agent, String serverName) {
        if (!AgentResourceAllow.isAllowedMcpServer(agent, serverName)) {
            return false;
        }
        Set<String> scoped = resolveAgentMcpScope(agent);
        return scoped.isEmpty() || scoped.contains(serverName);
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
