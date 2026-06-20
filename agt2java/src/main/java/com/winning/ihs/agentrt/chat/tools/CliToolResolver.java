package com.winning.ihs.agentrt.chat.tools;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.policy.AgentResourceAllow;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.tools.cli.CliToolService;
import org.springframework.ai.tool.ToolCallback;

import java.util.List;
import java.util.Set;

/** CLI 工具解析 — 按阈值全量注入或搜索模式。 */
public final class CliToolResolver {

    private static final Logger log = LoggerFactory.getLogger(CliToolResolver.class);

    private static final Set<String> DISCOVERY_TOOLS = AgentResourceAllow.CLI_BUILTIN_BRIDGE_TOOLS;

    private CliToolResolver() {
    }

    public static ToolFamilyResolution resolve(AgentInfo agent, List<ToolCallback> callbacks) {
        if (CliToolService.INSTANCE == null) {
            ToolResolverOps.removeDiscoveryTools(callbacks, DISCOVERY_TOOLS);
            return ToolFamilyResolution.empty();
        }
        try {
            List<ToolCallback> cliTools = CliToolService.INSTANCE.getToolCallbacksForAgent(agent);
            int count = cliTools != null ? cliTools.size() : 0;
            int threshold = AgentRTProp.INSTANCE.getCliSearchThreshold();
            if (count > 0 && count < threshold) {
                callbacks.addAll(cliTools);
                ToolResolverOps.removeDiscoveryTools(callbacks, DISCOVERY_TOOLS);
                log.debug("CLI full-inject mode: {} tools (< threshold {})", count, threshold);
                return new ToolFamilyResolution(count, false, ToolResolverOps.injectedNamesIfNeeded(agent, cliTools));
            }
            if (count >= threshold) {
                log.debug("CLI search mode: {} tools (>= threshold {})", count, threshold);
                return new ToolFamilyResolution(count, true, Set.of());
            }
            ToolResolverOps.removeDiscoveryTools(callbacks, DISCOVERY_TOOLS);
            return ToolFamilyResolution.empty();
        } catch (Exception e) {
            log.debug("No CLI tools available: {}", e.getMessage());
            ToolResolverOps.removeDiscoveryTools(callbacks, DISCOVERY_TOOLS);
            return ToolFamilyResolution.empty();
        }
    }
}
