package com.winning.ihs.agentrt.tools.mcp;

import com.winning.ihs.agentrt.tools.base.ToolInfo;

import com.winning.ihs.agentrt.chat.tools.McpAgentScope;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientInfo;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.core.mcpsdk.McpToolInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** 按 MCP server 分页列举工具 — 配合 {@code <mcp_inventory>} 使用。 */
public class McpListToolsTool extends McpBridgeTool {

    private static final Logger log = LoggerFactory.getLogger(McpListToolsTool.class);
    private static final int DEFAULT_PAGE_SIZE = 50;
    private static final int MAX_PAGE_SIZE = 100;

    public static volatile McpListToolsTool INSTANCE;

    public McpListToolsTool() {
        INSTANCE = this;
    }

    private static final String PROMPT_EN =
            "List MCP tools for one server (by name or connection URL from <mcp_inventory>).\n"
                    + "Use when the user asks how many tools a specific MCP server has, or wants tool names listed.\n"
                    + "Parameters: server (required), page (optional, default 1), page_size (optional, default 50, max 100).\n"
                    + "Only connected servers return tool names; offline servers return status and an empty list.";

    private static final String PROMPT_ZH =
            "列举指定 MCP 服务器的工具（server 填 <mcp_inventory> 中的服务器名或连接地址）。\n"
                    + "当用户问某个 MCP 有多少工具、要列出工具名时使用。\n"
                    + "参数：server（必填）、page（可选，默认 1）、page_size（可选，默认 50，最大 100）。\n"
                    + "仅 connected 的服务器返回工具名；未连接时返回状态与空列表。";

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }

    @Override
    public ToolInfo info() {
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }


    @Tool(name = "mcp_list_tools", description = "List MCP tools for one server (name or URL), paginated")
    public Map<String, Object> mcpListTools(
            @ToolParam(description = "MCP server name or connection URL from <mcp_inventory>") String server,
            @ToolParam(description = "Page number (1-based), default 1", required = false) Integer page,
            @ToolParam(description = "Page size, default 50, max 100", required = false) Integer page_size) {

        log.info("=== Tool call: mcp_list_tools server={} page={} page_size={} ===", server, page, page_size);

        if (server == null || server.isBlank()) {
            return error(400, "Error: 'server' is required (MCP server name or URL from <mcp_inventory>).");
        }
        if (McpClientService.INSTANCE == null) {
            return error(503, "Error: MCP client service not initialized.");
        }

        AgentInfo agent = McpAgentScope.resolveCurrentAgent();
        List<McpClientInfo> allowed = McpAgentScope.filterClients(
                agent, McpClientService.INSTANCE.listClients());
        Optional<McpClientInfo> matched = resolveServer(allowed, server.trim());
        if (matched.isEmpty()) {
            boolean zh = AgentRTProp.INSTANCE.isZh();
            String hint = allowed.isEmpty()
                    ? (zh ? "当前智能体无可用 MCP 服务器。" : "No MCP servers available for this agent.")
                    : (zh ? "可用: " + serverNames(allowed) : "Allowed: " + serverNames(allowed));
            return error(404, "Error: MCP server '" + server + "' not found in agent scope. " + hint);
        }

        McpClientInfo client = matched.get();
        int pageNum = page == null || page < 1 ? 1 : page;
        int pageSize = page_size == null ? DEFAULT_PAGE_SIZE : Math.min(Math.max(page_size, 1), MAX_PAGE_SIZE);

        List<Map<String, Object>> toolRows = new ArrayList<>();
        int total = 0;
        String status = client.status != null ? client.status : "unknown";
        if (McpClientService.INSTANCE.isServerConnected(client.name)) {
            List<McpToolInfo> all = McpClientService.INSTANCE.getToolInfoList().stream()
                    .filter(t -> client.name.equals(t.clientName()))
                    .toList();
            total = all.size();
            int from = (pageNum - 1) * pageSize;
            if (from < total) {
                int to = Math.min(from + pageSize, total);
                for (McpToolInfo info : all.subList(from, to)) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("tool_key", info.key());
                    row.put("originalName", info.originalName());
                    if (info.description() != null && !info.description().isBlank()) {
                        row.put("description", info.description());
                    }
                    toolRows.add(row);
                }
            }
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", McpClientService.INSTANCE.isServerConnected(client.name) ? 200 : 503);
        body.put("server", client.name);
        body.put("status", status);
        if (client.url != null && !client.url.isBlank()) {
            body.put("url", client.url);
        }
        body.put("total", total);
        body.put("page", pageNum);
        body.put("pageSize", pageSize);
        body.put("tools", toolRows);
        if (!McpClientService.INSTANCE.isServerConnected(client.name)) {
            body.put("message", AgentRTProp.INSTANCE.isZh()
                    ? "服务器未连接（status=" + status + "），无法列出工具。请稍后重试或查看 mcp_status。"
                    : "Server not connected (status=" + status + "); tool list unavailable. Try mcp_status.");
        } else if (total > pageNum * pageSize) {
            body.put("hasMore", true);
        }
        return body;
    }

    static Optional<McpClientInfo> resolveServer(List<McpClientInfo> clients, String serverOrUrl) {
        if (clients == null || clients.isEmpty() || serverOrUrl == null || serverOrUrl.isBlank()) {
            return Optional.empty();
        }
        String needle = serverOrUrl.trim();
        String needleLower = needle.toLowerCase(Locale.ROOT);
        for (McpClientInfo client : clients) {
            if (client.name != null && client.name.equalsIgnoreCase(needle)) {
                return Optional.of(client);
            }
        }
        for (McpClientInfo client : clients) {
            if (client.url != null && !client.url.isBlank()) {
                String url = client.url.trim();
                if (url.equalsIgnoreCase(needle) || url.toLowerCase(Locale.ROOT).contains(needleLower)) {
                    return Optional.of(client);
                }
            }
        }
        return Optional.empty();
    }

    private static String serverNames(List<McpClientInfo> clients) {
        return clients.stream()
                .map(c -> c.name)
                .filter(n -> n != null && !n.isBlank())
                .reduce((a, b) -> a + ", " + b)
                .orElse("");
    }

    private static Map<String, Object> error(int code, String message) {
        return Map.of("code", code, "message", message, "tools", List.of());
    }
}
