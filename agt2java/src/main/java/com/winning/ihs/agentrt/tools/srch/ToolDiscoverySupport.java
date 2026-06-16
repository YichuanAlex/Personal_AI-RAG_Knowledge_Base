package com.winning.ihs.agentrt.tools.srch;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.ToolDiscoveryConfig;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.rest.loader.RestToolService;
import com.winning.ihs.agentrt.rest.loader.SessionRestAuthGate;
import com.winning.ihs.agentrt.tools.cli.CliToolService;

import java.util.Set;

/** 统一 tool_search 激活条件与 LLM 可见性 */
public final class ToolDiscoverySupport {

    public static final Set<String> DISCOVERY_BRIDGE_TOOLS = Set.of("tool_search");
    public static final Set<String> FAMILY_SEARCH_TOOLS = Set.of(
            "mcp_search", "rest_search", "cli_search", "rest_list_services");
    public static final Set<String> STATUS_BRIDGE_TOOLS = Set.of("mcp_status", "rest_status");

    private ToolDiscoverySupport() {}

    public static boolean isPlanAgent(AgentInfo agent) {
        return agent != null && "plan".equalsIgnoreCase(agent.getName());
    }

    public static boolean isFederatedDiscoveryActive(AgentInfo agent) {
        ToolDiscoveryConfig cfg = AgentRTProp.INSTANCE.getDiscovery();
        if (cfg == null || !cfg.isEnabled()) {
            return false;
        }
        if (isPlanAgent(agent)) {
            return false;
        }
        return isAnyFamilySearchMode(agent);
    }

    public static boolean isAnyFamilySearchMode(AgentInfo agent) {
        return isMcpSearchMode(agent) || isRestSearchMode() || isCliSearchMode(agent);
    }

    public static boolean isMcpSearchMode(AgentInfo agent) {
        try {
            if (McpClientService.INSTANCE == null) {
                return false;
            }
            int count = agent != null
                    ? com.winning.ihs.agentrt.chat.tools.McpAgentScope.countToolsForAgent(agent)
                    : McpClientService.INSTANCE.getToolCallbacks().size();
            return count > 0 && count >= AgentRTProp.INSTANCE.getMcpSearchThreshold();
        } catch (Exception e) {
            return false;
        }
    }

    /** @deprecated 使用 {@link #isMcpSearchMode(AgentInfo)} */
    @Deprecated
    public static boolean isMcpSearchMode() {
        return isMcpSearchMode(null);
    }

    public static boolean isRestSearchMode() {
        try {
            if (!SessionRestAuthGate.isRestAvailableForCurrentSession()) {
                return false;
            }
            if (RestToolService.INSTANCE == null || !RestToolService.INSTANCE.isActive()) {
                return false;
            }
            int count = RestToolService.INSTANCE.getEstimatedToolCount();
            return count > 0 && count >= AgentRTProp.INSTANCE.getRestSearchThreshold();
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean isCliSearchMode(AgentInfo agent) {
        try {
            if (CliToolService.INSTANCE == null) {
                return false;
            }
            int count = CliToolService.INSTANCE.getToolCallbacksForAgent(agent).size();
            return count > 0 && count >= AgentRTProp.INSTANCE.getCliSearchThreshold();
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean isHiddenFromLlm(String toolName) {
        ToolDiscoveryConfig cfg = AgentRTProp.INSTANCE.getDiscovery();
        if (cfg == null || !cfg.isEnabled()) {
            return false;
        }
        if (!cfg.isExposeFamilySearch() && FAMILY_SEARCH_TOOLS.contains(toolName)) {
            return true;
        }
        if (!cfg.isExposeStatus() && STATUS_BRIDGE_TOOLS.contains(toolName)) {
            return true;
        }
        return false;
    }
}
