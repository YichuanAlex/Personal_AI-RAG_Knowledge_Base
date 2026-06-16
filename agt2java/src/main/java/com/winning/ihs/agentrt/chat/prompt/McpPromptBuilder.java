package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.chat.tools.McpAgentScope;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;

/** MCP 工具说明与 server 目录概要。 */
final class McpPromptBuilder {

    private McpPromptBuilder() {
    }

    static String buildMcpUsageBlock(AgentInfo agent) {
        if (McpClientService.INSTANCE == null) {
            return "";
        }
        int mcpToolCount = McpAgentScope.countToolsForAgent(agent);
        if (mcpToolCount <= 0) {
            return "";
        }
        int threshold = AgentRTProp.INSTANCE.getMcpSearchThreshold();
        if (mcpToolCount >= threshold) {
            return "\n\n" + McpClientService.INSTANCE.buildServerSummary(agent);
        }
        boolean zh = AgentRTProp.INSTANCE.isZh();
        if (zh) {
            return "\n\n<mcp_tools>\n"
                    + "已连接 MCP，工具以 {服务器名}_{工具名} 注册在你的工具列表中（例如 mdt_clinical_xxx）。\n"
                    + "请直接调用带前缀的工具名，不要假设存在无前缀的 consultation_* 函数。\n"
                    + "可用 mcp_status 查看连接状态。\n"
                    + "</mcp_tools>";
        }
        return "\n\n<mcp_tools>\n"
                + "MCP is connected. Tools appear in your tool list as {server}_{tool_name} "
                + "(e.g. mdt_clinical_consultation_application_get_by_id).\n"
                + "Invoke the prefixed name directly; bare names like consultation_* are not registered.\n"
                + "Use mcp_status for connection health.\n"
                + "</mcp_tools>";
    }

    static String buildMcpCatalogSummary(AgentInfo agent) {
        if (!ToolDiscoveryPromptSupport.isMcpSearchMode(agent) || McpClientService.INSTANCE == null) {
            return "";
        }
        return "\n\n" + McpClientService.INSTANCE.buildServerCatalogSummary(agent);
    }
}
