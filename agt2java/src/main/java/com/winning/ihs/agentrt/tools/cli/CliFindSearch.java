package com.winning.ihs.agentrt.tools.cli;

import com.winning.ihs.agentrt.find.engine.SearchDocument;
import com.winning.ihs.agentrt.find.engine.SearchEngine;
import com.winning.ihs.agentrt.find.engine.SearchResult;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class CliFindSearch {

    private final List<CliToolEntry> entries;
    private final List<SearchDocument> documents;
    private final Map<String, CliToolEntry> entryById;
    private final SearchEngine engine;

    private CliFindSearch(List<CliToolEntry> entries,
                            List<SearchDocument> documents,
                            Map<String, CliToolEntry> entryById,
                            SearchEngine engine) {
        this.entries = List.copyOf(entries);
        this.documents = List.copyOf(documents);
        this.entryById = Map.copyOf(entryById);
        this.engine = engine;
    }

    public static CliFindSearch build(List<CliToolEntry> entries) {
        List<SearchDocument> docs = new ArrayList<>();
        Map<String, CliToolEntry> byId = new HashMap<>();
        List<CliToolEntry> source = entries != null ? entries : List.of();
        for (CliToolEntry entry : source) {
            SearchDocument doc = CliSearchDocumentAdapter.toDocument(entry);
            docs.add(doc);
            byId.put(doc.getId(), entry);
        }
        SearchEngine searchEngine = SearchEngine.builder()
                .cliPreset()
                .optimalPipeline()
                .build();
        searchEngine.index(docs);
        return new CliFindSearch(source, docs, byId, searchEngine);
    }

    public List<CliToolSearchTool.ScoredEntry> searchScored(String query, int topK) {
        if (entries.isEmpty()) {
            return List.of();
        }
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) {
            return entries.stream()
                    .limit(Math.max(topK, 1))
                    .map(e -> new CliToolSearchTool.ScoredEntry(e, 0))
                    .toList();
        }
        int limit = topK > 0 ? topK : entries.size();
        List<SearchResult> results = engine.search(q, documents, limit);
        List<CliToolSearchTool.ScoredEntry> scored = new ArrayList<>(results.size());
        for (SearchResult result : results) {
            CliToolEntry entry = entryById.get(result.document().getId());
            if (entry != null) {
                scored.add(new CliToolSearchTool.ScoredEntry(entry, result.score()));
            }
        }
        return scored;
    }

    public List<SearchResult> search(String query, int topK) {
        return searchScored(query, topK).stream()
                .map(s -> new SearchResult(
                        CliSearchDocumentAdapter.toDocument(s.entry()), s.score()))
                .toList();
    }
}
