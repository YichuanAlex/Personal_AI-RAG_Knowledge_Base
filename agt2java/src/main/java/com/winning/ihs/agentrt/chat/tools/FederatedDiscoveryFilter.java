package com.winning.ihs.agentrt.chat.tools;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.tools.srch.ToolDiscoverySupport;
import org.springframework.ai.tool.ToolCallback;

import java.util.List;

/** 统一工具发现开启时，隐藏各族的 search 桥接工具。 */
public final class FederatedDiscoveryFilter {

    private static final Logger log = LoggerFactory.getLogger(FederatedDiscoveryFilter.class);

    private FederatedDiscoveryFilter() {
    }

    public static void stripHiddenTools(List<ToolCallback> callbacks, AgentInfo agent) {
        if (!ToolDiscoverySupport.isFederatedDiscoveryActive(agent)) {
            return;
        }
        callbacks.removeIf(cb -> ToolDiscoverySupport.isHiddenFromLlm(cb.getToolDefinition().name()));
        log.debug("Federated tool discovery active: tool_search enabled, family search tools hidden");
    }
}
