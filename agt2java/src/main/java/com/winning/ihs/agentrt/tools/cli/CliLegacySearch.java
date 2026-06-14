package com.winning.ihs.agentrt.tools.cli;

import com.winning.ihs.agentrt.find.engine.SearchResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** CLI 旧检索逻辑 — bench 对比用 */
public final class CliLegacySearch {

    private static final double WEIGHT_NAME = 3.0;
    private static final double WEIGHT_DESC = 2.0;
    private static final double WEIGHT_SCHEMA = 1.0;

    private CliLegacySearch() {}

    public static List<CliToolSearchTool.ScoredEntry> searchScored(List<CliToolEntry> entries, String query, int topK) {
        if (entries == null || entries.isEmpty()) {
            return List.of();
        }
        String[] tokens = tokenize(query);
        List<CliToolSearchTool.ScoredEntry> scored = new ArrayList<>();
        for (CliToolEntry entry : entries) {
            double score = scoreEntry(entry, tokens);
            if (score > 0) {
                scored.add(new CliToolSearchTool.ScoredEntry(entry, score));
            }
        }
        scored.sort((a, b) -> Double.compare(b.score(), a.score()));
        int limit = topK > 0 ? Math.min(topK, scored.size()) : scored.size();
        return scored.subList(0, limit);
    }

    public static List<SearchResult> search(List<CliToolEntry> entries, String query, int topK) {
        return searchScored(entries, query, topK).stream()
                .map(s -> new SearchResult(
                        CliSearchDocumentAdapter.toDocument(s.entry()), s.score()))
                .toList();
    }

    static String[] tokenize(String query) {
        String[] parts = query.toLowerCase(Locale.ROOT).split("[\\s,;，；。、/\\\\\\-_]+");
        List<String> tokens = new ArrayList<>();
        for (String p : parts) {
            p = p.trim();
            if (!p.isEmpty()) {
                tokens.add(p);
            }
        }
        return tokens.stream().distinct().toArray(String[]::new);
    }

    private static double scoreEntry(CliToolEntry entry, String[] tokens) {
        double score = 0;
        String name = entry.exposeAs().toLowerCase(Locale.ROOT);
        String code = entry.toolCode() != null ? entry.toolCode().toLowerCase(Locale.ROOT) : "";
        String desc = entry.description() != null ? entry.description().toLowerCase(Locale.ROOT) : "";
        String schema = entry.inputSchemaJson() != null ? entry.inputSchemaJson().toLowerCase(Locale.ROOT) : "";
        for (String token : tokens) {
            if (token.isEmpty()) {
                continue;
            }
            if (name.contains(token) || code.contains(token)) {
                score += WEIGHT_NAME;
            }
            if (desc.contains(token)) {
                score += WEIGHT_DESC;
            }
            if (schema.contains(token)) {
                score += WEIGHT_SCHEMA;
            }
        }
        return score;
    }
}
