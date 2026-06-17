package com.winning.ihs.agentrt.chat.tools;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.AgentResourceAllow;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.rest.loader.RestToolService;
import com.winning.ihs.agentrt.rest.loader.SessionRestAuthGate;
import org.springframework.ai.tool.ToolCallback;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** Rest 工具解析 — 会话鉴权 + 阈值全量注入或搜索模式。 */
public final class RestToolResolver {

    private static final Logger log = LoggerFactory.getLogger(RestToolResolver.class);

    private static final Set<String> DISCOVERY_TOOLS = AgentResourceAllow.REST_BUILTIN_BRIDGE_TOOLS;

    private RestToolResolver() {
    }

    public static ToolFamilyResolution resolve(AgentInfo agent, List<ToolCallback> callbacks) {
        if (!SessionRestAuthGate.isRestAvailableForCurrentSession()
                || RestToolService.INSTANCE == null
                || !RestToolService.INSTANCE.isActive()) {
            ToolResolverOps.removeDiscoveryTools(callbacks, DISCOVERY_TOOLS);
            return ToolFamilyResolution.empty();
        }
        try {
            int count = RestToolService.INSTANCE.getEstimatedToolCount();
            int threshold = AgentRTProp.INSTANCE.getRestSearchThreshold();
            if (count > 0 && count < threshold) {
                List<ToolCallback> restTools = filterByAgentPolicy(
                        RestToolService.INSTANCE.getToolCallbacks(), agent);
                callbacks.addAll(restTools);
                removeSearchBridgeTools(callbacks);
                log.debug("Rest full-inject mode: {} tools (< threshold {})", count, threshold);
                return new ToolFamilyResolution(count, false, ToolResolverOps.injectedNamesIfNeeded(agent, restTools));
            }
            if (count >= threshold) {
                log.debug("Rest search mode: {} tools (>= threshold {})", count, threshold);
                return new ToolFamilyResolution(count, true, Set.of());
            }
            ToolResolverOps.removeDiscoveryTools(callbacks, DISCOVERY_TOOLS);
            return ToolFamilyResolution.empty();
        } catch (Exception e) {
            log.debug("No Rest tools available: {}", e.getMessage());
            ToolResolverOps.removeDiscoveryTools(callbacks, DISCOVERY_TOOLS);
            return ToolFamilyResolution.empty();
        }
    }

    private static void removeSearchBridgeTools(List<ToolCallback> callbacks) {
        callbacks.removeIf(cb -> {
            String name = cb.getToolDefinition().name();
            return "rest_search".equals(name) || "rest_list_services".equals(name) || "rest_help".equals(name);
        });
    }

    private static List<ToolCallback> filterByAgentPolicy(List<ToolCallback> restTools, AgentInfo agent) {
        if (restTools == null || restTools.isEmpty()) {
            return List.of();
        }
        if (agent == null || !AgentResourceAllow.hasToolPolicy(agent)) {
            return restTools;
        }
        return restTools.stream()
                .filter(cb -> AgentResourceAllow.isCallableBuiltinTool(agent, cb.getToolDefinition().name()))
                .collect(Collectors.toList());
    }
}
