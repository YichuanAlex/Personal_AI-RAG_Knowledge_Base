package com.winning.ihs.agentrt.tools.srch;

import com.winning.ihs.agentrt.rest.loader.RestToolKeys;

import java.util.List;

/** tool_search 结果与 MCP/REST 桥接误用的路由提示 */
public final class ToolFamilyRoutingHints {

    private ToolFamilyRoutingHints() {
    }

    public static String buildSearchWorkflow(List<ToolSearchHit> hits, boolean zh) {
        if (hits == null || hits.isEmpty()) {
            return null;
        }
        ToolFamily dominant = hits.get(0).family();
        boolean sameFamily = hits.stream().allMatch(h -> h.family() == dominant);
        if (sameFamily) {
            return workflowForFamily(dominant, zh);
        }
        return zh
                ? "按每条结果的 family 选桥接：REST→rest_help+rest_call，MCP→mcp_help+mcp_call，CLI→cli_tool(mode=help)+cli_tool；禁止混用"
                : "Follow each hit's family: REST→rest_help+rest_call, MCP→mcp_help+mcp_call, CLI→cli_tool; do not mix";
    }

    public static String restMisrouteFromMcp(String toolKey, boolean zh) {
        if (!looksLikeRestToolKey(toolKey)) {
            return null;
        }
        if (zh) {
            return "Error: '" + toolKey + "' 是 REST 工具（family=rest），请用 rest_help(tool_key)，"
                    + "不要用 mcp_help。流程：tool_search → rest_help → rest_call。";
        }
        return "Error: '" + toolKey + "' is a REST tool (family=rest). Use rest_help(tool_key), not mcp_help. "
                + "Workflow: tool_search → rest_help → rest_call.";
    }

    public static boolean looksLikeRestToolKey(String toolKey) {
        return RestToolKeys.parse(toolKey) != null;
    }

    private static String workflowForFamily(ToolFamily family, boolean zh) {
        return switch (family) {
            case REST -> zh
                    ? "选定一条 → rest_help(同一 tool_key) → rest_call 执行；禁止用 mcp_help/mcp_call"
                    : "Pick one → rest_help(same tool_key) → rest_call; do not use mcp_help/mcp_call";
            case MCP -> zh
                    ? "选定一条 → mcp_help(同一 tool_key) → mcp_call 执行"
                    : "Pick one → mcp_help(same tool_key) → mcp_call";
            case CLI -> zh
                    ? "选定一条 → cli_tool(mode=help, tool_key=...) → cli_tool 执行"
                    : "Pick one → cli_tool(mode=help, tool_key=...) → cli_tool";
        };
    }
}
