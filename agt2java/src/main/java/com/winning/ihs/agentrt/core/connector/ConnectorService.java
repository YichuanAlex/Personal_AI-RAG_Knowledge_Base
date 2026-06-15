package com.winning.ihs.agentrt.core.connector;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.AgentResourceAllow;
import com.winning.ihs.agentrt.core.agents.McpPolicy;
import com.winning.ihs.agentrt.core.agents.ToolsPolicy;
import com.winning.ihs.agentrt.core.bundle.BundleRuntime;
import com.winning.ihs.agentrt.core.bundle.BundleScopeService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientInfo;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.core.mcpsdk.McpToolKeys;
import com.winning.ihs.agentrt.rest.loader.RestToolService;
import com.winning.ihs.agentrt.rest.loader.SessionRestAuthGate;
import com.winning.ihs.agentrt.rest.model.RestPartition;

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
        SessionConnectorPreference.SessionConnectorState pref =
                SessionConnectorPreference.getState(sessionId);
        List<Map<String, Object>> items = new ArrayList<>();
        items.addAll(listMcpConnectors(agent, sessionId, pref));
        items.addAll(listRestConnectors(agent, sessionId, pref));
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("items", items);
        payload.put("count", items.size());
        return payload;
    }

    private static List<Map<String, Object>> listMcpConnectors(
            AgentInfo agent,
            String sessionId,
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
        List<Map<String, Object>> rows = new ArrayList<>();
        for (String server : candidates) {
            if (!isBoundMcpServer(agent, server)) {
                continue;
            }
            McpClientInfo client = clientByName.get(server);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("kind", "mcp");
            row.put("id", server);
            row.put("name", server);
            row.put("description", client != null && client.type != null ? client.type : "mcp");
            row.put("status", resolveMcpStatus(client));
            row.put("sessionEnabled", pref.disabledMcp().isEmpty() || !pref.disabledMcp().contains(server));
            rows.add(row);
        }
        return rows;
    }

    private static List<Map<String, Object>> listRestConnectors(
            AgentInfo agent,
            String sessionId,
            SessionConnectorPreference.SessionConnectorState pref) {
        if (agent == null || RestToolService.INSTANCE == null || !RestToolService.INSTANCE.isActive()) {
            return List.of();
        }
        boolean sessionAuthed = SessionRestAuthGate.isRestAvailableForSession(sessionId);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (RestPartition partition : RestToolService.INSTANCE.listPartitions()) {
            if (partition == null || !partition.enabled()) {
                continue;
            }
            if (!isBoundRestPartition(agent, partition.code())) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("kind", "rest");
            row.put("id", partition.code());
            row.put("name", displayRestName(partition));
            row.put("description", partition.summary() != null ? partition.summary() : partition.code());
            row.put("status", resolveRestStatus(partition, sessionAuthed));
            row.put("sessionEnabled",
                    pref.disabledRest().isEmpty() || !pref.disabledRest().contains(partition.code()));
            rows.add(row);
        }
        return rows;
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

    static boolean isBoundRestPartition(AgentInfo agent, String partitionCode) {
        if (agent == null || partitionCode == null || partitionCode.isBlank()) {
            return false;
        }
        if ("plan".equalsIgnoreCase(agent.getName())) {
            return false;
        }
        if (!AgentResourceAllow.hasToolPolicy(agent)) {
            return true;
        }
        ToolsPolicy tools = agent.getTools();
        if (tools.getAllow() != null && tools.getAllow().contains("*")) {
            return true;
        }
        String prefix = partitionCode + "__";
        return matchesRestPrefix(tools.getAllow(), prefix)
                || matchesRestPrefix(tools.getAsk(), prefix)
                || matchesRestPrefix(tools.getDeny(), prefix);
    }

    private static boolean matchesRestPrefix(List<String> patterns, String prefix) {
        if (patterns == null || prefix == null) {
            return false;
        }
        for (String pattern : patterns) {
            if (pattern == null) {
                continue;
            }
            if ("*".equals(pattern) || pattern.startsWith(prefix) || prefix.startsWith(pattern)) {
                return true;
            }
        }
        return false;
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

    private static String resolveRestStatus(RestPartition partition, boolean sessionAuthed) {
        if (partition == null) {
            return "unknown";
        }
        if (partition.hasEndpoint()) {
            return "available";
        }
        if (partition.isCallableInSession()) {
            return sessionAuthed ? "available" : "pending";
        }
        return "unavailable";
    }

    private static String displayRestName(RestPartition partition) {
        if (partition.summary() != null && !partition.summary().isBlank()) {
            return partition.summary();
        }
        return partition.code();
    }
}
