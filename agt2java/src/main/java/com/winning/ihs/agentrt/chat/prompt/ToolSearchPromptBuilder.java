package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;

/** 统一工具发现 workflow {@code <tool_discovery>} 与 federated 目录概要。 */
final class ToolSearchPromptBuilder {

    static final ToolDiscoverySegment TOOL_DISCOVERY = new ToolDiscoverySegment();
    static final DeferredCatalogSegment DEFERRED_CATALOG = new DeferredCatalogSegment();

    private ToolSearchPromptBuilder() {
    }

    static String buildToolDiscoveryBlock(AgentInfo agent) {
        return TOOL_DISCOVERY.buildOrEmpty(new SysPromptContext(null, null, null, agent));
    }

    static String buildDeferredCatalogSummaries(AgentInfo agent) {
        return DEFERRED_CATALOG.buildOrEmpty(new SysPromptContext(null, null, null, agent));
    }

    static final class ToolDiscoverySegment extends AbsSysPromptBuilder {

        ToolDiscoverySegment() {
            super("tool-discovery");
        }

        @Override
        public boolean applies(SysPromptContext ctx) {
            return ToolSearchPromptSupport.isUnifiedToolSearchActive(ctx.agent());
        }

        @Override
        public String build(SysPromptContext ctx) {
            StringBuilder sb = new StringBuilder("\n\n<tool_discovery>\n");
            if (zh()) {
                sb.append("外部工具（REST/MCP/CLI）未全量注入。统一流程：\n");
                sb.append("1. tool_search(query) → 返回 family + tool_key + invoke\n");
                sb.append("2. 参数不清楚 → rest_help（REST）、mcp_help（MCP）或 cli_tool(mode=help)（CLI）\n");
                sb.append("3. 按 family 执行 rest_call / mcp_call / cli_tool\n");
                sb.append("禁止混用：family=rest 的结果只能用 rest_help + rest_call，勿用 mcp_help/mcp_call。\n");
                sb.append("业务数据（科室/医生/患者/医嘱/Winex/Akso）优先选 family=rest 的结果。\n");
                sb.append("用户指定 REST/MCP/CLI 时，可用 tool_search(query, family=rest|mcp|cli)。\n");
            } else {
                sb.append("External tools (REST/MCP/CLI) are not fully injected. Unified workflow:\n");
                sb.append("1. tool_search(query) → family + tool_key + invoke\n");
                sb.append("2. If params unclear → rest_help (REST), mcp_help (MCP), or cli_tool(mode=help) (CLI)\n");
                sb.append("3. Execute via rest_call / mcp_call / cli_tool by family\n");
                sb.append("Do not mix families: family=rest → rest_help + rest_call only, never mcp_help/mcp_call.\n");
                sb.append("For business data (departments, doctors, patients, orders, Winex/Akso), prefer family=rest.\n");
                sb.append("When user specifies REST/MCP/CLI, use tool_search(query, family=rest|mcp|cli).\n");
            }
            sb.append("</tool_discovery>");
            return sb.toString();
        }
    }

    static final class DeferredCatalogSegment extends AbsSysPromptBuilder {

        DeferredCatalogSegment() {
            super("deferred-catalog");
        }

        @Override
        public String build(SysPromptContext ctx) {
            StringBuilder sb = new StringBuilder();
            appendIfPresent(sb, McpPromptBuilder.USAGE.buildOrEmpty(ctx));
            appendIfPresent(sb, RestPromptBuilder.USAGE.buildUsageSummary());
            return sb.toString();
        }
    }
}
