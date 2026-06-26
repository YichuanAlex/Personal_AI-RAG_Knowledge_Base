package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.tools.cli.CliToolService;

/** 工具能力路由 {@code <capability_routing>} 与 compact reminder 文案。 */
final class ToolSearchRouteBuilder {

    static final CapabilityRoutingSegment CAPABILITY_ROUTING = new CapabilityRoutingSegment();

    private ToolSearchRouteBuilder() {
    }

    static String buildCapabilityRoutingBlock(AgentInfo agent) {
        return CAPABILITY_ROUTING.buildOrEmpty(new SysPromptContext(null, null, null, agent));
    }

    static String buildCompactReminder(AgentInfo agent) {
        return ReminderBuilder.INSTANCE.buildOrEmpty(new SysPromptContext(null, null, null, agent));
    }

    static final class CapabilityRoutingSegment extends AbsSysPromptBuilder {

        CapabilityRoutingSegment() {
            super("capability-routing");
        }

        @Override
        public boolean applies(SysPromptContext ctx) {
            return !PromptAgentSupport.isPlanAgent(ctx.agent());
        }

        @Override
        public String build(SysPromptContext ctx) {
            return wrapCapabilityRouting(ctx.agent(), false);
        }
    }

    static String wrapCapabilityRouting(AgentInfo agent, boolean compact) {
        boolean restAvailable = RestPromptBuilder.isRestCatalogAvailable();
        boolean mcpAvailable = ToolSearchPromptSupport.isMcpConnected(agent);
        boolean cliAvailable = isCliAvailable(agent);
        boolean unifiedSearch = ToolSearchPromptSupport.isUnifiedToolSearchActive(agent);
        String tag = compact ? "reminder" : "capability_routing";
        StringBuilder sb = new StringBuilder(compact ? "<" + tag + ">\n" : "\n\n<" + tag + ">\n");
        if (AgentRTProp.INSTANCE.isZh()) {
            sb.append(compact ? "工具路由提醒：\n" : "按任务类型选择工具，不要混用或通过 bash/扫目录猜测 API：\n");
            if (unifiedSearch) {
                appendRoutingLine(sb, true,
                        "不确定外部工具 → tool_search；按结果 family 执行 rest_call / mcp_call / cli_tool");
            }
            appendRoutingLine(sb, mcpAvailable,
                    "用户问有哪些 MCP 服务 → 读 <mcp_inventory>；问某 MCP 工具列表 → mcp_list_tools(server=名或地址)");
            appendRoutingLine(sb, restAvailable,
                    "用户问有哪些 REST 分区 → 读 <rest_inventory>；问某分区接口列表 → rest_list_tools(partition=code)");
            appendRoutingLine(sb, restAvailable && unifiedSearch,
                    "业务数据（科室、医生、患者、医嘱、Winex/Akso）→ tool_search(query, family=rest) + rest_call");
            appendRoutingLine(sb, mcpAvailable && unifiedSearch,
                    "外部集成（Tushare、浏览器、Datadog 等）→ tool_search(query, family=mcp) + mcp_call");
            appendRoutingLine(sb, cliAvailable && unifiedSearch,
                    "数字空间 CLI 包（邮件、TFS 等）→ tool_search(query, family=cli) + cli_tool");
            appendRoutingLine(sb, true,
                    "本地文件与代码 → read/grep/glob/list；写入 write_begin + write_content，修改 edit");
            if (!compact) {
                sb.append("用户明确要求 REST/MCP/CLI 时，必须按指定路径执行。");
            }
        } else {
            sb.append(compact ? "Tool routing reminder:\n" : "Route by task type; do not mix tool families or guess APIs via bash/directory scans:\n");
            if (unifiedSearch) {
                appendRoutingLine(sb, true,
                        "Unsure which external tool → tool_search; invoke rest_call / mcp_call / cli_tool by family");
            }
            appendRoutingLine(sb, mcpAvailable,
                    "User asks which MCP servers exist → read <mcp_inventory>; tool names → mcp_list_tools(server=name or URL)");
            appendRoutingLine(sb, restAvailable,
                    "User asks which REST partitions exist → read <rest_inventory>; operations → rest_list_tools(partition=code)");
            appendRoutingLine(sb, restAvailable && unifiedSearch,
                    "Business data → tool_search(query, family=rest) + rest_call");
            appendRoutingLine(sb, mcpAvailable && unifiedSearch,
                    "External MCP integrations → tool_search(query, family=mcp) + mcp_call");
            appendRoutingLine(sb, cliAvailable && unifiedSearch,
                    "DgSpace CLI packages → tool_search(query, family=cli) + cli_tool");
            appendRoutingLine(sb, true,
                    "Local files/code → read/grep/glob/list; writes write_begin + write_content, edits edit");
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

    static String buildPlanReminder() {
        if (AgentRTProp.INSTANCE.isZh()) {
            return "<reminder>\n当前为 plan 模式：用 todo_add 维护待办；本模式不执行业务 REST/MCP 调用。\n</reminder>";
        }
        return "<reminder>\nPlan mode: use todo_add for todos; do not invoke REST/MCP bridges in this mode.\n</reminder>";
    }
}
