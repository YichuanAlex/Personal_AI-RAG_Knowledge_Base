package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.find.engine.SearchDocument;
import com.winning.ihs.agentrt.find.engine.SearchEngine;
import com.winning.ihs.agentrt.find.engine.SearchResult;
import com.winning.ihs.agentrt.rest.model.RestToolInfo;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 单分区 REST 检索 — 基于 find P-OPT 管道（Jieba + Expand + Union + L4RestSearchScorer）。
 */
public final class RestPartitionSearchIndex {

    private final List<RestToolInfo> tools;
    private final List<SearchDocument> documents;
    private final Map<String, RestToolInfo> toolByKey;
    private final SearchEngine engine;

    private RestPartitionSearchIndex(List<RestToolInfo> tools,
                                     List<SearchDocument> documents,
                                     Map<String, RestToolInfo> toolByKey,
                                     SearchEngine engine) {
        this.tools = List.copyOf(tools);
        this.documents = List.copyOf(documents);
        this.toolByKey = Map.copyOf(toolByKey);
        this.engine = engine;
    }

    public static RestPartitionSearchIndex build(List<RestToolInfo> tools) {
        List<SearchDocument> docs = new ArrayList<>();
        Map<String, RestToolInfo> byKey = new HashMap<>();
        List<RestToolInfo> source = tools != null ? tools : List.of();
        for (RestToolInfo tool : source) {
            docs.add(RestSearchDocumentAdapter.toDocument(tool));
            byKey.put(tool.toolKey(), tool);
        }
        SearchEngine searchEngine = SearchEngine.builder()
                .restPreset()
                .scorer(new L4RestSearchScorer())
                .optimalPipeline()
                .build();
        searchEngine.index(docs);
        return new RestPartitionSearchIndex(source, docs, byKey, searchEngine);
    }

    public int size() {
        return tools.size();
    }

    public List<RestToolInfo> search(String query, int topK) {
        return searchScored(query, topK).stream().map(RestSearchIndex.ScoredTool::info).toList();
    }

    public List<RestSearchIndex.ScoredTool> searchScored(String query, int topK) {
        if (tools.isEmpty()) {
            return List.of();
        }
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) {
            int limit = Math.max(topK, 1);
            return tools.stream()
                    .limit(limit)
                    .map(t -> new RestSearchIndex.ScoredTool(t, 0))
                    .toList();
        }
        int limit = topK > 0 ? topK : tools.size();
        List<SearchResult> results = engine.search(q, documents, limit);
        List<RestSearchIndex.ScoredTool> scored = new ArrayList<>(results.size());
        for (SearchResult result : results) {
            RestToolInfo info = toolByKey.get(result.document().getId());
            if (info != null) {
                scored.add(new RestSearchIndex.ScoredTool(info, result.score()));
            }
        }
        return scored;
    }
}
