package com.winning.ihs.agentrt.tools.mcp;

import com.winning.ihs.agentrt.core.mcpsdk.McpToolInfo;
import com.winning.ihs.agentrt.find.engine.SearchResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * MCP 旧检索逻辑 — 保留供单元测试与 bench 对比。
 */
public final class McpLegacySearch {

    private static final double WEIGHT_TOOL_NAME = 3.0;
    private static final double WEIGHT_DESCRIPTION = 2.0;
    private static final double WEIGHT_SCHEMA = 1.0;
    private static final double BONUS_EXACT_PHRASE = 5.0;

    private McpLegacySearch() {}

    public static List<McpFindSearch.ScoredTool> searchScored(List<McpToolInfo> tools, String query, int topK) {
        if (tools == null || tools.isEmpty()) {
            return List.of();
        }
        String[] tokens = tokenize(query);
        List<McpFindSearch.ScoredTool> scored = new ArrayList<>();
        for (McpToolInfo tool : tools) {
            double score = scoreTool(tool, tokens);
            if (score > 0) {
                scored.add(new McpFindSearch.ScoredTool(tool, score));
            }
        }
        scored.sort((a, b) -> Double.compare(b.score(), a.score()));
        int limit = topK > 0 ? Math.min(topK, scored.size()) : scored.size();
        return scored.subList(0, limit);
    }

    public static List<SearchResult> search(List<McpToolInfo> tools, String query, int topK) {
        return searchScored(tools, query, topK).stream()
                .map(s -> new SearchResult(
                        McpSearchDocumentAdapter.toDocument(s.tool()), s.score()))
                .toList();
    }

    public static String[] tokenize(String query) {
        String[] parts = query.toLowerCase().split("[\\s,;，；。、/\\\\\\-_]+");
        List<String> tokens = new ArrayList<>();
        for (String p : parts) {
            p = p.trim();
            if (p.isEmpty()) {
                continue;
            }
            boolean hasChinese = p.chars().anyMatch(c -> c >= 0x4e00 && c <= 0x9fff);
            if (hasChinese && p.length() > 1) {
                tokens.add(p);
                for (char c : p.toCharArray()) {
                    if (c >= 0x4e00 && c <= 0x9fff) {
                        tokens.add(String.valueOf(c));
                    }
                }
            } else {
                tokens.add(p);
            }
        }
        return tokens.stream().distinct().toArray(String[]::new);
    }

    public static double scoreTool(McpToolInfo tool, String[] tokens) {
        double score = 0;
        String toolName = tool.originalName() != null ? tool.originalName().toLowerCase() : "";
        String toolKey = tool.key() != null ? tool.key().toLowerCase() : "";
        String desc = tool.description() != null ? tool.description().toLowerCase() : "";
        String schemaKeywords = extractSchemaKeywords(tool.inputSchema());

        for (String token : tokens) {
            if (token.isEmpty()) {
                continue;
            }
            if (toolName.contains(token) || toolKey.contains(token)) {
                score += WEIGHT_TOOL_NAME;
            }
            if (desc.contains(token)) {
                score += WEIGHT_DESCRIPTION;
            }
            if (!schemaKeywords.isEmpty() && schemaKeywords.contains(token)) {
                score += WEIGHT_SCHEMA;
            }
        }

        String queryLower = String.join(" ", tokens).toLowerCase();
        if (desc.contains(queryLower)) {
            score += BONUS_EXACT_PHRASE;
        }
        return score;
    }

    @SuppressWarnings("unchecked")
    public static String extractSchemaKeywords(Map<String, Object> schema) {
        if (schema == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        Object properties = schema.get("properties");
        if (properties instanceof Map) {
            Map<String, Object> props = (Map<String, Object>) properties;
            for (Map.Entry<String, Object> entry : props.entrySet()) {
                sb.append(entry.getKey().toLowerCase()).append(" ");
                if (entry.getValue() instanceof Map) {
                    Map<String, Object> propDef = (Map<String, Object>) entry.getValue();
                    Object propDesc = propDef.get("description");
                    if (propDesc != null) {
                        sb.append(propDesc.toString().toLowerCase()).append(" ");
                    }
                }
            }
        }
        return sb.toString().trim();
    }
}
