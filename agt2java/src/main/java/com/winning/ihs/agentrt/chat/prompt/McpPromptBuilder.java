package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.chat.tools.McpAgentScope;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientInfo;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;

import java.util.ArrayList;
import java.util.List;

/**
 * MCP system prompt — 固定两块：
 * <ul>
 *   <li>{@code <mcp_inventory>} — 权限内 MCP 服务目录（context 末尾）</li>
 *   <li>{@code <mcp_usage>} — 调用方式（context 中部 tool blocks）</li>
 * </ul>
 */
final class McpPromptBuilder {

    static final InventorySegment INVENTORY = new InventorySegment();
    static final UsageSegment USAGE = new UsageSegment();

    private McpPromptBuilder() {
    }

    static String buildMcpInventoryBlock(AgentInfo agent) {
        return INVENTORY.buildOrEmpty(new SysPromptContext(null, null, null, agent));
    }

    static String buildMcpUsageBlock(AgentInfo agent) {
        return USAGE.buildOrEmpty(new SysPromptContext(null, null, null, agent));
    }

    /** {@code <mcp_inventory>} — 权限内 MCP 服务目录；具体工具名用 {@code mcp_list_tools}。 */
    static final class InventorySegment extends AbsSysPromptBuilder {

        InventorySegment() {
            super("mcp-inventory");
        }

        @Override
        public String build(SysPromptContext ctx) {
            AgentInfo agent = ctx.agent();
            if (McpClientService.INSTANCE == null) {
                return "";
            }
            List<McpClientInfo> clients = McpAgentScope.filterClients(
                    agent, McpClientService.INSTANCE.listClients());
            if (clients.isEmpty()) {
                return "";
            }
            List<McpClientInfo> ready = new ArrayList<>();
            List<McpClientInfo> notReady = new ArrayList<>();
            int readyToolTotal = 0;
            for (McpClientInfo client : clients) {
                if (isConnected(client)) {
                    ready.add(client);
                    readyToolTotal += toolCount(client);
                } else {
                    notReady.add(client);
                }
            }
            StringBuilder sb = new StringBuilder("\n\n<mcp_inventory>\n");
            if (zh()) {
                sb.append("本块为权限内 MCP **目录**（非工具全名列表）。\n");
                sb.append("- 问有哪些 MCP 服务 → 读本块；\n");
                sb.append("- 问某 MCP 有多少/哪些工具 → mcp_list_tools(server=服务器名或连接地址)；\n");
                sb.append("- 问连接状态详情 → mcp_status；\n");
                sb.append("- 执行能力 → ");
                if (ToolSearchPromptSupport.isUnifiedToolSearchActive(agent)) {
                    sb.append("tool_search(family=mcp) + mcp_call。\n");
                } else {
                    sb.append("直接调用 {server}_{tool}。\n");
                }
                sb.append(String.format("汇总：共 %d 个 MCP（权限内）；%d 个可调用（connected，合计 %d 个工具）；%d 个未就绪。\n\n",
                        clients.size(), ready.size(), readyToolTotal, notReady.size()));
            } else {
                sb.append("MCP **inventory** for this agent (not full tool names).\n");
                sb.append("- Which MCP servers exist → read this block;\n");
                sb.append("- Tool count/names for one server → mcp_list_tools(server=name or URL);\n");
                sb.append("- Live connection details → mcp_status;\n");
                sb.append("- Execute → ");
                if (ToolSearchPromptSupport.isUnifiedToolSearchActive(agent)) {
                    sb.append("tool_search(family=mcp) + mcp_call.\n");
                } else {
                    sb.append("invoke {server}_{tool} directly.\n");
                }
                sb.append(String.format("Summary: %d MCP server(s) in scope; %d callable (connected, %d tools); %d not ready.\n\n",
                        clients.size(), ready.size(), readyToolTotal, notReady.size()));
            }
            if (!ready.isEmpty()) {
                sb.append(zh() ? "【可调用 — connected，可 mcp_call / tool_search】\n" : "【Callable — connected】\n");
                sb.append(formatServerBriefList(ready, zh()));
                sb.append('\n');
            }
            if (!notReady.isEmpty()) {
                sb.append(zh()
                        ? "【未就绪 — 仅可告知存在，禁止 mcp_call；列工具时 mcp_list_tools 返回空】\n"
                        : "【Not ready — inventory only; do not mcp_call】\n");
                sb.append(formatServerBriefList(notReady, zh()));
            }
            sb.append("</mcp_inventory>");
            return sb.toString();
        }
    }

    static final class UsageSegment extends AbsSysPromptBuilder {

        UsageSegment() {
            super("mcp-usage");
        }

        @Override
        public String build(SysPromptContext ctx) {
            AgentInfo agent = ctx.agent();
            if (McpClientService.INSTANCE == null) {
                return "";
            }
            int mcpToolCount = McpAgentScope.countToolsForAgent(agent);
            if (mcpToolCount <= 0) {
                return "";
            }
            boolean searchMode = mcpToolCount >= com.winning.ihs.agentrt.core.config.AgentRTProp.INSTANCE.getMcpSearchThreshold();
            StringBuilder sb = new StringBuilder("\n\n<mcp_usage>\n");
            if (searchMode) {
                appendSearchModeUsage(sb, zh());
            } else {
                appendDirectModeUsage(sb, zh());
            }
            if (zh()) {
                sb.append("服务目录见 <mcp_inventory>；某 server 工具列表见 mcp_list_tools。\n");
                sb.append("需要实时连接详情时可调用 mcp_status。\n");
            } else {
                sb.append("See <mcp_inventory> for servers; mcp_list_tools for per-server tool names.\n");
                sb.append("Use mcp_status for live connection details when needed.\n");
            }
            sb.append("</mcp_usage>");
            return sb.toString();
        }
    }

    private static void appendDirectModeUsage(StringBuilder sb, boolean zh) {
        if (zh) {
            sb.append("MCP 工具已注入工具列表，命名格式为 {服务器名}_{工具名}（例如 tdx_xxx）。\n");
            sb.append("请直接调用带前缀的工具名；勿假设存在无前缀的函数名。\n");
        } else {
            sb.append("MCP tools are in your tool list as {server}_{tool_name} (e.g. tdx_xxx).\n");
            sb.append("Invoke the prefixed name directly; do not assume bare tool names exist.\n");
        }
    }

    private static void appendSearchModeUsage(StringBuilder sb, boolean zh) {
        if (zh) {
            sb.append("MCP 工具未全量注入（数量过多）。推荐流程：\n");
            sb.append("1. tool_search(query=\"你需要的能力\", family=mcp) → 返回 tool_key\n");
            sb.append("2. mcp_help(tool_key) → 查看 inputSchema 与 exampleArguments（mcp_call 前必调）\n");
            sb.append("3. mcp_call(tool_key=\"...\", arguments=\"{...}\") → 执行 MCP 工具\n");
        } else {
            sb.append("MCP tools are not fully injected (too many). Recommended workflow:\n");
            sb.append("1. tool_search(query=\"what you need\", family=mcp) → returns tool_key\n");
            sb.append("2. mcp_help(tool_key) → inputSchema + exampleArguments (required before mcp_call)\n");
            sb.append("3. mcp_call(tool_key=\"...\", arguments=\"{...}\") → executes the MCP tool\n");
        }
    }

    private static boolean isConnected(McpClientInfo client) {
        return client != null && "connected".equalsIgnoreCase(client.status);
    }

    private static int toolCount(McpClientInfo client) {
        return client.tools != null ? client.tools.size() : 0;
    }

    private static String formatServerBriefList(List<McpClientInfo> clients, boolean zh) {
        StringBuilder sb = new StringBuilder();
        for (McpClientInfo client : clients) {
            int toolCount = toolCount(client);
            String type = client.type != null ? client.type : "unknown";
            String status = client.status != null ? client.status : "unknown";
            sb.append("- **").append(client.name).append("**");
            if (zh) {
                sb.append("（").append(type).append("，").append(status).append("，")
                        .append(toolCount).append(" 个工具");
            } else {
                sb.append(" (").append(type).append(", ").append(status).append(", ")
                        .append(toolCount).append(" tools");
            }
            if (client.url != null && !client.url.isBlank()) {
                sb.append(zh ? "，地址 " : ", url ").append(client.url);
            }
            sb.append(zh ? "）\n" : ")\n");
        }
        return sb.toString();
    }
}
