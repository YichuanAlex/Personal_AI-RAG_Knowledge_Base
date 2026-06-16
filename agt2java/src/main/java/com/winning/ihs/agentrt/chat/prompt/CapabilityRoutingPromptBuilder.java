package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.tools.cli.CliToolService;

/** 工具能力路由 {@code <capability_routing>} 与 compact reminder 文案。 */
final class CapabilityRoutingPromptBuilder {

    private CapabilityRoutingPromptBuilder() {
    }

    static String buildCapabilityRoutingBlock(AgentInfo agent) {
        if (PromptAgentSupport.isPlanAgent(agent)) {
            return "";
        }
        return wrapCapabilityRouting(agent, false);
    }

    static String buildCompactReminder(AgentInfo agent) {
        if (PromptAgentSupport.isPlanAgent(agent)) {
            return buildPlanReminder();
        }
        return wrapCapabilityRouting(agent, true);
    }

    private static String wrapCapabilityRouting(AgentInfo agent, boolean compact) {
        boolean restAvailable = RestPromptBuilder.isRestCatalogAvailable();
        boolean mcpAvailable = ToolDiscoveryPromptSupport.isMcpConnected(agent);
        boolean cliAvailable = isCliAvailable(agent);
        boolean federated = ToolDiscoveryPromptSupport.isFederatedDiscoveryActive(agent);
        boolean zh = AgentRTProp.INSTANCE.isZh();
        String tag = compact ? "reminder" : "capability_routing";
        StringBuilder sb = new StringBuilder(compact ? "<" + tag + ">\n" : "\n\n<" + tag + ">\n");
        if (zh) {
            sb.append(compact ? "工具路由提醒：\n" : "按任务类型选择工具，不要混用或通过 bash/扫目录猜测 API：\n");
            if (federated) {
                appendRoutingLine(sb, true,
                        "不确定外部工具 → tool_search；按结果 family 执行 rest_call / mcp_call / cli_tool");
                appendRoutingLine(sb, restAvailable,
                        "业务数据（科室、医生、患者、医嘱、Winex/Akso）→ 优先 family=rest");
            } else {
                appendRoutingLine(sb, restAvailable,
                        "业务数据（科室、医生、患者、医嘱、Winex/Akso）→ rest_search + rest_call");
                appendRoutingLine(sb, mcpAvailable,
                        "外部集成（Tushare、浏览器、Datadog 等）→ mcp_search + mcp_call");
                appendRoutingLine(sb, cliAvailable,
                        "数字空间 CLI 包（邮件、TFS 等）→ cli_search + cli_tool");
            }
            appendRoutingLine(sb, true,
                    "本地文件与代码 → read/grep/glob/list（必要时 write/edit），勿用 bash 扫目录");
            if (!compact) {
                sb.append("用户明确要求 REST/MCP/CLI 时，必须按指定路径执行。");
            }
        } else {
            sb.append(compact ? "Tool routing reminder:\n" : "Route by task type; do not mix tool families or guess APIs via bash/directory scans:\n");
            if (federated) {
                appendRoutingLine(sb, true,
                        "Unsure which external tool → tool_search; invoke rest_call / mcp_call / cli_tool by family");
                appendRoutingLine(sb, restAvailable,
                        "Business data → prefer family=rest in tool_search results");
            } else {
                appendRoutingLine(sb, restAvailable,
                        "Business data → rest_search + rest_call");
                appendRoutingLine(sb, mcpAvailable,
                        "External MCP integrations → mcp_search + mcp_call");
                appendRoutingLine(sb, cliAvailable,
                        "DgSpace CLI packages → cli_search + cli_tool");
            }
            appendRoutingLine(sb, true,
                    "Local files/code → read/grep/glob/list; avoid bash directory scans");
            if (!compact) {
                sb.append("When the user explicitly requests REST, MCP, or CLI, follow that path only.");
            }
        }
        sb.append("\n</").append(tag).append(">");
        return sb.toString();
    }

    private static void appendRoutingLine(StringBuilder sb, boolean enabled, String line) {
        if (!enabled) {
            return;
        }
        sb.append("- ").append(line).append('\n');
    }

    private static boolean isCliAvailable(AgentInfo agent) {
        if (CliToolService.INSTANCE == null) {
            return false;
        }
        try {
            return !CliToolService.INSTANCE.getToolCallbacksForAgent(agent).isEmpty();
        } catch (Exception e) {
            return false;
        }
    }

    private static String buildPlanReminder() {
        if (AgentRTProp.INSTANCE.isZh()) {
            return "<reminder>\n当前为 plan 模式：用 todo_add 维护待办，用 plan_exit 结束规划；本模式不执行业务 REST/MCP 调用。\n</reminder>";
        }
        return "<reminder>\nPlan mode: use todo_add for todos and plan_exit when done; do not invoke REST/MCP bridges in this mode.\n</reminder>";
    }
}
