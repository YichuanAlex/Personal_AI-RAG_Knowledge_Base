package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.chat.tools.McpAgentScope;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.tools.srch.ToolDiscoverySupport;

/** 工具发现模式判定 — 供 prompt 各 builder 共享。 */
final class ToolSearchPromptSupport {

    private ToolSearchPromptSupport() {
    }

    static boolean isMcpSearchMode(AgentInfo agent) {
        return ToolDiscoverySupport.isMcpSearchMode(agent);
    }

    static boolean isRestSearchMode() {
        return ToolDiscoverySupport.isRestSearchMode();
    }

    static boolean isFederatedDiscoveryActive(AgentInfo agent) {
        return ToolDiscoverySupport.isFederatedDiscoveryActive(agent);
    }

    /** 任一外部工具族处于搜索模式 — 统一走 tool_search。 */
    static boolean isUnifiedToolSearchActive(AgentInfo agent) {
        return isFederatedDiscoveryActive(agent);
    }

    static boolean isMcpConnected(AgentInfo agent) {
        if (McpClientService.INSTANCE == null) {
            return false;
        }
        return McpAgentScope.countToolsForAgent(agent) > 0;
    }
}
