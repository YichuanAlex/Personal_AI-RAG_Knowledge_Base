package com.winning.ihs.agentrt.tools.srch;

import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.group.EffectiveAgentResolver;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.tools.base.OtherTool;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

/** 统一外部工具搜索 — 跨 REST / MCP / CLI */
public class ToolSearchTool extends OtherTool {

    private static final Logger log = LoggerFactory.getLogger(ToolSearchTool.class);

    private static final String PROMPT_EN =
            "Search external tools across REST, MCP, and CLI catalogs by natural language query.\n"
                    + "Returns family, tool_key, invoke (rest_call/mcp_call/cli_tool), and optional help.\n"
                    + "Use this as the ONLY discovery entry when unsure which tool family to use.\n"
                    + "Optional family filter: rest | mcp | cli. Optional scope: REST partition, MCP server, or CLI package.";

    private static final String PROMPT_ZH =
            "按自然语言跨 REST / MCP / CLI 统一搜索外部工具。\n"
                    + "返回 family、tool_key、invoke（rest_call/mcp_call/cli_tool）及可选 help。\n"
                    + "不确定用哪个工具族时，只用 tool_search 发现外部工具。\n"
                    + "可选 family 过滤：rest | mcp | cli；scope 可为 REST 分区、MCP 服务器或 CLI 包名。";

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }

    @Override
    public ToolInfo info() {
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }


    @Tool(name = "tool_search", description = "Unified search across REST, MCP, and CLI tools. Returns family, tool_key, invoke bridge, and help hint.")
    public String toolSearch(
            @ToolParam(description = "Natural language description of the capability you need") String query,
            @ToolParam(description = "Optional family filter: rest, mcp, or cli", required = false) String family,
            @ToolParam(description = "Optional scope: REST partition, MCP server name, or CLI package id", required = false) String scope,
            @ToolParam(description = "Max results, default from config, max 30", required = false) Integer topK) {
        log.debug("tool_search query='{}' family='{}' scope='{}' topK={}", query, family, scope, topK);
        return ToolSearchService.search(query, family, scope, topK, resolveCurrentAgent());
    }

    private static AgentInfo resolveCurrentAgent() {
        String agentName = ContextHolder.getAgentName();
        if (agentName == null || agentName.isBlank()) {
            return null;
        }
        Agent runtime = EffectiveAgentResolver.resolveRuntime(agentName);
        return runtime != null ? runtime.info() : null;
    }
}
