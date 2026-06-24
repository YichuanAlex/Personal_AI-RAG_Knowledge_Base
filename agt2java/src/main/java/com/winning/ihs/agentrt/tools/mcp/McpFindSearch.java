package com.winning.ihs.agentrt.tools.mcp;

import com.winning.ihs.agentrt.core.mcpsdk.McpToolInfo;
import com.winning.ihs.agentrt.find.engine.SearchDocument;
import com.winning.ihs.agentrt.find.engine.SearchEngine;
import com.winning.ihs.agentrt.find.engine.SearchResult;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** MCP find P-OPT 管道 */
public final class McpFindSearch {

    public record ScoredTool(McpToolInfo tool, double score) {}

    private final List<McpToolInfo> tools;
    private final List<SearchDocument> documents;
    private final Map<String, McpToolInfo> toolByKey;
    private final SearchEngine engine;

    private McpFindSearch(List<McpToolInfo> tools,
                          List<SearchDocument> documents,
                          Map<String, McpToolInfo> toolByKey,
                          SearchEngine engine) {
        this.tools = List.copyOf(tools);
        this.documents = List.copyOf(documents);
        this.toolByKey = Map.copyOf(toolByKey);
        this.engine = engine;
    }

    public static McpFindSearch build(List<McpToolInfo> tools) {
        List<SearchDocument> docs = new ArrayList<>();
        Map<String, McpToolInfo> byKey = new HashMap<>();
        List<McpToolInfo> source = tools != null ? tools : List.of();
        for (McpToolInfo tool : source) {
            SearchDocument doc = McpSearchDocumentAdapter.toDocument(tool);
            docs.add(doc);
            byKey.put(doc.getId(), tool);
        }
        SearchEngine searchEngine = SearchEngine.builder()
                .mcpPreset()
                .optimalPipeline()
                .build();
        searchEngine.index(docs);
        return new McpFindSearch(source, docs, byKey, searchEngine);
    }

    public List<ScoredTool> searchScored(String query, int topK) {
        if (tools.isEmpty()) {
            return List.of();
        }
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) {
            return tools.stream()
                    .limit(Math.max(topK, 1))
                    .map(t -> new ScoredTool(t, 0))
                    .toList();
        }
        int limit = topK > 0 ? topK : tools.size();
        List<SearchResult> results = engine.search(q, documents, limit);
        List<ScoredTool> scored = new ArrayList<>(results.size());
        for (SearchResult result : results) {
            McpToolInfo tool = toolByKey.get(result.document().getId());
            if (tool != null) {
                scored.add(new ScoredTool(tool, result.score()));
            }
        }
        return scored;
    }

    public List<SearchResult> search(String query, int topK) {
        return searchScored(query, topK).stream()
                .map(s -> new SearchResult(
                        McpSearchDocumentAdapter.toDocument(s.tool()), s.score()))
                .toList();
    }
}
