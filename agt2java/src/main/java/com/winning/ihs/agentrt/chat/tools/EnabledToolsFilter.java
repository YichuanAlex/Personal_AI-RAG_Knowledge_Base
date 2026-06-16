package com.winning.ihs.agentrt.chat.tools;

import com.winning.ihs.agentrt.chat.service.ChatTemplate;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.AgentResourceAllow;
import com.winning.ihs.agentrt.tools.db.DbQueryTool;
import com.winning.ihs.agentrt.tools.db.WorkspaceDbGate;
import com.winning.ihs.agentrt.tools.srch.ToolDiscoverySupport;
import org.springframework.ai.tool.ToolCallback;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** 按 ChatTemplate.enabledTools 过滤，并保留各工具族桥接/已注入工具。 */
public final class EnabledToolsFilter {

    private static final Set<String> MCP_DISCOVERY_TOOLS = AgentResourceAllow.MCP_BUILTIN_BRIDGE_TOOLS;
    private static final Set<String> CLI_DISCOVERY_TOOLS = AgentResourceAllow.CLI_BUILTIN_BRIDGE_TOOLS;
    private static final Set<String> REST_DISCOVERY_TOOLS = AgentResourceAllow.REST_BUILTIN_BRIDGE_TOOLS;
    private static final Set<String> DB_BRIDGE_TOOLS = AgentResourceAllow.DB_BUILTIN_BRIDGE_TOOLS;
    private static final Set<String> FEDERATED_DISCOVERY_TOOLS = AgentResourceAllow.DISCOVERY_BRIDGE_TOOLS;

    private EnabledToolsFilter() {
    }

    public static List<ToolCallback> apply(
            List<ToolCallback> callbacks,
            AgentInfo agent,
            ChatTemplate template,
            ResolveFamilies families) {
        List<String> enabledTools = template.getEnabledTools();
        if (enabledTools == null || enabledTools.isEmpty()) {
            return callbacks;
        }
        Set<String> enabledSet = new HashSet<>(enabledTools);
        if (enabledSet.contains("*")) {
            return callbacks;
        }
        Set<String> alwaysAllow = buildAlwaysAllowSet(agent, families);
        return callbacks.stream()
                .filter(cb -> {
                    String name = cb.getToolDefinition().name();
                    return alwaysAllow.contains(name) || enabledSet.contains(name);
                })
                .collect(Collectors.toCollection(java.util.ArrayList::new));
    }

    private static Set<String> buildAlwaysAllowSet(AgentInfo agent, ResolveFamilies families) {
        Set<String> alwaysAllow = new HashSet<>();
        boolean notPlan = agent == null || !"plan".equalsIgnoreCase(agent.getName());
        appendFamilyAllow(alwaysAllow, families.mcp(), MCP_DISCOVERY_TOOLS, notPlan);
        appendFamilyAllow(alwaysAllow, families.cli(), CLI_DISCOVERY_TOOLS, notPlan);
        appendRestFamilyAllow(alwaysAllow, families.rest(), notPlan);
        if (ToolDiscoverySupport.isFederatedDiscoveryActive(agent)) {
            alwaysAllow.addAll(FEDERATED_DISCOVERY_TOOLS);
        }
        if (DbQueryTool.hasConfig() && notPlan && WorkspaceDbGate.isDbAvailableForCurrentSession()) {
            alwaysAllow.addAll(DB_BRIDGE_TOOLS);
        }
        return alwaysAllow;
    }

    private static void appendFamilyAllow(
            Set<String> alwaysAllow,
            ToolFamilyResolution family,
            Set<String> discoveryTools,
            boolean notPlan) {
        if (family.toolCount() > 0 && notPlan) {
            alwaysAllow.addAll(discoveryTools);
        }
        if (family.searchMode()) {
            alwaysAllow.addAll(discoveryTools);
        } else if (family.toolCount() > 0) {
            alwaysAllow.addAll(family.injectedToolNames());
        }
    }

    private static void appendRestFamilyAllow(
            Set<String> alwaysAllow,
            ToolFamilyResolution family,
            boolean notPlan) {
        if (family.toolCount() > 0 && notPlan) {
            alwaysAllow.addAll(REST_DISCOVERY_TOOLS);
        }
        if (family.searchMode()) {
            alwaysAllow.addAll(REST_DISCOVERY_TOOLS);
        } else if (family.toolCount() > 0) {
            alwaysAllow.addAll(family.injectedToolNames());
            alwaysAllow.add("rest_status");
            alwaysAllow.add("rest_call");
        }
    }
}
