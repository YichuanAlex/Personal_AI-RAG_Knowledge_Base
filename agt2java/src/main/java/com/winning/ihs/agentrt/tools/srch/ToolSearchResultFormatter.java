package com.winning.ihs.agentrt.tools.srch;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.ToolDiscoveryConfig;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** tool_search JSON 输出 */
public final class ToolSearchResultFormatter {

    private static final ObjectMapper JSON = new ObjectMapper();

    private ToolSearchResultFormatter() {}

    public static String format(String query, List<ToolSearchHit> hits, String hint) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("query", query);
            payload.put("count", hits.size());
            List<Map<String, Object>> rows = new ArrayList<>();
            for (int i = 0; i < hits.size(); i++) {
                ToolSearchHit hit = hits.get(i);
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("rank", i + 1);
                row.put("family", hit.family().id());
                row.put("tool_key", hit.toolKey());
                row.put("score", hit.score());
                row.put("title", hit.title());
                if (hit.description() != null && !hit.description().isBlank()) {
                    row.put("description", hit.description());
                }
                if (hit.meta() != null && !hit.meta().isEmpty()) {
                    row.put("meta", hit.meta());
                }
                row.put("invoke", hit.invokeTool());
                if (hit.helpTool() != null) {
                    if (hit.family() == ToolFamily.CLI) {
                        row.put("help", "cli_tool(mode=help)");
                    } else {
                        row.put("help", hit.helpTool());
                    }
                }
                rows.add(row);
            }
            payload.put("results", rows);
            if (hint != null && !hint.isBlank()) {
                payload.put("hint", hint);
            }
            boolean zh = AgentRTProp.INSTANCE.isZh();
            payload.put("workflow", zh
                    ? "选定一条 → mcp_help(同一 tool_key) → mcp_call 执行"
                    : "Pick one result → mcp_help(same tool_key) → mcp_call");
            return JSON.writerWithDefaultPrettyPrinter().writeValueAsString(payload);
        } catch (Exception e) {
            return fallbackText(query, hits, hint);
        }
    }

    private static String fallbackText(String query, List<ToolSearchHit> hits, String hint) {
        StringBuilder sb = new StringBuilder();
        sb.append("Found ").append(hits.size()).append(" tool(s) for '").append(query).append("'\n\n");
        for (int i = 0; i < hits.size(); i++) {
            ToolSearchHit hit = hits.get(i);
            sb.append(i + 1).append(". [").append(hit.family().id()).append("] ")
                    .append(hit.toolKey()).append(" (").append(hit.invokeTool()).append(")\n");
            if (hit.description() != null && !hit.description().isBlank()) {
                sb.append("   ").append(hit.description()).append('\n');
            }
        }
        if (hint != null && !hint.isBlank()) {
            sb.append("\nHint: ").append(hint).append('\n');
        }
        return sb.toString();
    }

    public static String buildEmptyHint(String query, Map<ToolFamily, List<ToolSearchHit>> perFamily) {
        ToolDiscoveryConfig cfg = AgentRTProp.INSTANCE.getDiscovery();
        if (cfg == null) {
            return null;
        }
        boolean zh = AgentRTProp.INSTANCE.isZh();
        boolean restAvailable = perFamily.containsKey(ToolFamily.REST);
        boolean mcpOnly = perFamily.size() == 1 && perFamily.containsKey(ToolFamily.MCP);
        if (ToolSearchMerger.looksLikeRestBusinessQuery(query) && restAvailable && mcpOnly) {
            return zh
                    ? "业务数据（Winex/Akso）请用 tool_search(query, family=rest) 重试"
                    : "For Winex/Akso business APIs, retry with tool_search(query, family=rest)";
        }
        return null;
    }
}
