package com.winning.ihs.agentrt.rag.eval;

import com.winning.ihs.agentrt.rag.api.*;
import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.retrieve.RetrievalPipeline;
import com.winning.ihs.agentrt.rag.spi.*;

import java.util.*;
import java.util.stream.Collectors;

public class RetrievalReplay {

    public enum FailureAttribution {
        SOURCE_NOT_PARSED,
        SOURCE_REJECTED_BY_QUALITY_GATE,
        GOLD_EVIDENCE_FRAGMENTED,
        GOLD_EVIDENCE_NOT_INDEXED,
        LEXICAL_MISS,
        DENSE_MISS,
        FUSION_DEMOTED,
        RERANK_DEMOTED,
        DIVERSITY_SUPPRESSED,
        PARENT_EXPANSION_ERROR,
        TOPK_TRUNCATED,
        GOLDEN_LABEL_ERROR,
        UNKNOWN
    }

    public record RerankMigration(String id, int beforeRank, double beforeScore, int afterRank, double afterScore) {}

    public record ReplayEntry(
            String queryId,
            String queryText,
            List<String> goldenEvidence,
            List<ScoredRecord> bm25Candidates,
            List<ScoredRecord> denseCandidates,
            List<ScoredRecord> rrfCandidates,
            List<RerankMigration> rerankMigration,
            String s2bDecision,
            List<KnowledgePassage> finalTopK,
            FailureAttribution attribution,
            String attributionDetail,
            int indexedFragmentCount,
            int totalFragmentCount,
            String category,
            String difficulty,
            String docCategory
    ) {}

    public record ReplayContext(
            RetrievalPipeline pipeline,
            RagLexicalRetriever lexical,
            RagEmbedder embedder,
            RagVectorStore vectorStore,
            List<VectorRecord> allRecords,
            RagProperties props,
            String scope,
            String collection
    ) {}

    public static ReplayEntry analyze(
            String queryId, String queryText, List<String> goldenEvidence,
            String category, String difficulty, String docCategory,
            ReplayContext ctx
    ) {
        int topK = ctx.props().getTopK();
        int fetchK = topK * 3;
        String scope = ctx.scope();
        String col = ctx.collection();
        List<VectorRecord> records = ctx.allRecords();

        RunDebug debug = runDebug(queryText, topK, ctx);
        List<ScoredRecord> bm25 = ctx.lexical().search(queryText, List.of(), fetchK, null, scope, col);
        float[] vec = ctx.embedder().embed(queryText);
        List<ScoredRecord> dense = ctx.vectorStore().search(vec, fetchK, null, scope, col);

        List<ScoredRecord> rrf = debug.rrf;
        List<ScoredRecord> reranked = debug.reranked;
        boolean rerankApplied = reranked != null && !reranked.isEmpty();
        List<KnowledgePassage> finalPassages = debug.finalPassages;
        String s2bDecision = debug.s2bDecision;

        List<RerankMigration> migration = buildRerankMigration(rrf, reranked);

        FailureAttribution attr;
        String detail;
        int indexedCount = 0;
        int totalCount = goldenEvidence.size();

        for (String f : goldenEvidence) {
            if (records.stream().anyMatch(r -> r.content().contains(f))) indexedCount++;
        }

        attr = determineAttribution(goldenEvidence, records, bm25, dense, rrf,
                reranked, rerankApplied, finalPassages, false);
        detail = buildDetail(attr, goldenEvidence, bm25, dense, rrf, reranked, finalPassages, records, rerankApplied);

        return new ReplayEntry(queryId, queryText, goldenEvidence,
                bm25, dense, rrf, migration, s2bDecision, finalPassages,
                attr, detail, indexedCount, totalCount,
                category, difficulty, docCategory);
    }

    private record RunDebug(
            List<ScoredRecord> rrf,
            List<ScoredRecord> reranked,
            List<KnowledgePassage> finalPassages,
            String s2bDecision
    ) {}

    private static RunDebug runDebug(String queryText, int topK, ReplayContext ctx) {
        RagQuery rq = new RagQuery(queryText, ctx.scope(), ctx.collection(), null,
                topK, 0.0, RetrieveMode.HYBRID, true);
        DebugRetrieveResult debug = ctx.pipeline().executeDebug(rq);

        List<ScoredRecord> rrf = null;
        List<ScoredRecord> reranked = null;
        List<KnowledgePassage> finalPassages = null;
        String s2bDecision = "none";

        for (var s : debug.stages()) {
            switch (s.stageName()) {
                case "rrfCandidates" -> rrf = castList(s.data());
                case "reranked" -> reranked = castList(s.data());
                case "parentExpanded" -> s2bDecision = "parentExpanded";
                case "finalPassages" -> finalPassages = castPassageList(s.data());
            }
        }
        if (rrf == null) rrf = List.of();
        if (reranked == null) reranked = List.of();
        if (finalPassages == null) finalPassages = List.of();

        return new RunDebug(rrf, reranked, finalPassages, s2bDecision);
    }

    @SuppressWarnings("unchecked")
    private static <T> List<T> castList(Object data) {
        if (data instanceof List<?> l) return (List<T>) l;
        return List.of();
    }

    @SuppressWarnings("unchecked")
    private static List<KnowledgePassage> castPassageList(Object data) {
        if (data instanceof List<?> l) {
            for (Object o : l) {
                if (o instanceof KnowledgePassage) return (List<KnowledgePassage>) l;
            }
        }
        return List.of();
    }

    static List<RerankMigration> buildRerankMigration(
            List<ScoredRecord> rrf, List<ScoredRecord> reranked) {
        if (rrf == null || reranked == null || reranked.isEmpty()) return List.of();
        Map<String, Integer> rrfRank = new HashMap<>();
        for (int i = 0; i < rrf.size(); i++) rrfRank.put(rrf.get(i).id(), i);

        List<RerankMigration> result = new ArrayList<>();
        for (int i = 0; i < reranked.size(); i++) {
            var p = reranked.get(i);
            Integer before = rrfRank.get(p.id());
            if (before != null) {
                result.add(new RerankMigration(p.id(), before + 1, rrf.get(before).score(), i + 1, p.score()));
            }
        }
        result.sort(Comparator.comparingInt(RerankMigration::beforeRank));
        return result;
    }

    static FailureAttribution determineAttribution(
            List<String> fragments,
            List<VectorRecord> allRecords,
            List<ScoredRecord> bm25Candidates,
            List<ScoredRecord> denseCandidates,
            List<ScoredRecord> rrfCandidates,
            List<ScoredRecord> rerankedRecords,
            boolean rerankApplied,
            List<KnowledgePassage> finalPassages,
            boolean diversityApplied
    ) {
        if (fragments.isEmpty()) return null;

        Map<FailureAttribution, Integer> counts = new HashMap<>();

        for (String f : fragments) {
            boolean indexed = allRecords.stream().anyMatch(r -> r.content().contains(f));
            if (!indexed) {
                counts.merge(allRecords.isEmpty() ? FailureAttribution.SOURCE_NOT_PARSED : FailureAttribution.GOLD_EVIDENCE_NOT_INDEXED, 1, Integer::sum);
                continue;
            }

            boolean inLex = bm25Candidates.stream().anyMatch(r -> r.content().contains(f));
            boolean inDen = denseCandidates.stream().anyMatch(r -> r.content().contains(f));

            if (!inLex && !inDen) {
                counts.merge(FailureAttribution.LEXICAL_MISS, 1, Integer::sum);
                continue;
            }

            boolean inRrf = rrfCandidates.stream().anyMatch(r -> r.content().contains(f));
            if (!inRrf) {
                if (inLex && !inDen) counts.merge(FailureAttribution.DENSE_MISS, 1, Integer::sum);
                else if (!inLex) counts.merge(FailureAttribution.LEXICAL_MISS, 1, Integer::sum);
                else counts.merge(FailureAttribution.FUSION_DEMOTED, 1, Integer::sum);
                continue;
            }

            if (rerankApplied && !rerankedRecords.stream().anyMatch(r -> r.content().contains(f))) {
                if (diversityApplied && finalPassages.stream().noneMatch(p -> p.content().contains(f))) {
                    counts.merge(FailureAttribution.DIVERSITY_SUPPRESSED, 1, Integer::sum);
                } else {
                    counts.merge(FailureAttribution.RERANK_DEMOTED, 1, Integer::sum);
                }
                continue;
            }

            if (!finalPassages.stream().anyMatch(p -> p.content().contains(f))) {
                counts.merge(FailureAttribution.TOPK_TRUNCATED, 1, Integer::sum);
            }
        }

        if (counts.isEmpty()) return null;
        return counts.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .orElse(FailureAttribution.UNKNOWN);
    }

    static String buildDetail(
            FailureAttribution attr, List<String> fragments,
            List<ScoredRecord> bm25, List<ScoredRecord> dense,
            List<ScoredRecord> rrf, List<ScoredRecord> rerankedRecords,
            List<KnowledgePassage> fin, List<VectorRecord> records,
            boolean rerankApplied
    ) {
        if (attr == null) return "All golden fragments found in final top-K.";
        if (fragments.isEmpty()) return "No golden evidence (negative query).";

        List<String> missing = new ArrayList<>();
        for (String f : fragments) {
            boolean found = fin.stream().anyMatch(p -> p.content().contains(f));
            if (!found) missing.add(f);
        }

        String base = switch (attr) {
            case SOURCE_NOT_PARSED -> "No documents in store.";
            case SOURCE_REJECTED_BY_QUALITY_GATE -> "Source rejected by quality gate.";
            case GOLD_EVIDENCE_FRAGMENTED -> "Golden evidence fragmented across chunks.";
            case GOLD_EVIDENCE_NOT_INDEXED -> "Golden evidence not found in any indexed chunk.";
            case LEXICAL_MISS -> "Not found in BM25 top candidates.";
            case DENSE_MISS -> "Not found in dense vector top candidates.";
            case FUSION_DEMOTED -> "Present in individual lane but lost during RRF fusion.";
            case RERANK_DEMOTED -> "Present in RRF but dropped by reranker.";
            case DIVERSITY_SUPPRESSED -> "Present in rerank but suppressed by diversity pooler.";
            case PARENT_EXPANSION_ERROR -> "Parent expansion (s2b) merge error.";
            case TOPK_TRUNCATED -> "Present in candidates but truncated before final top-K.";
            case GOLDEN_LABEL_ERROR -> "Golden evidence label may be incorrect.";
            case UNKNOWN -> "Could not determine root cause.";
        };

        String fragInfo = missing.isEmpty() ? "" : " Missing fragments: " + String.join(", ", missing);
        return base + fragInfo;
    }

    public static String toJson(ReplayEntry entry) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n");
        jsonField(sb, "queryId", entry.queryId(), 1);
        jsonField(sb, "queryText", entry.queryText(), 1);
        jsonStrList(sb, "goldenEvidence", entry.goldenEvidence(), 1);
        jsonScoredList(sb, "bm25Candidates", entry.bm25Candidates(), 1);
        jsonScoredList(sb, "denseCandidates", entry.denseCandidates(), 1);
        jsonScoredList(sb, "rrfCandidates", entry.rrfCandidates(), 1);

        jsonRerankMig(sb, "rerankMigration", entry.rerankMigration(), 1);
        jsonField(sb, "s2bDecision", entry.s2bDecision(), 1);

        sb.append("  \"finalTopK\": [\n");
        for (int i = 0; i < entry.finalTopK().size(); i++) {
            var p = entry.finalTopK().get(i);
            sb.append("    {\"rank\": ").append(i + 1)
                    .append(", \"id\": \"").append(escape(p.id()))
                    .append("\", \"score\": ").append(String.format("%.6f", p.score()))
                    .append("}");
            if (i < entry.finalTopK().size() - 1) sb.append(",");
            sb.append("\n");
        }
        sb.append("  ],\n");

        jsonField(sb, "failureAttribution", entry.attribution() != null ? entry.attribution().name() : "NONE", 1);
        jsonField(sb, "attributionDetail", entry.attributionDetail(), 1);
        jsonField(sb, "indexedFragmentCount", String.valueOf(entry.indexedFragmentCount()), 1);
        jsonField(sb, "totalFragmentCount", String.valueOf(entry.totalFragmentCount()), 1);
        sb.append("  \"category\": \"").append(entry.category()).append("\",\n");
        sb.append("  \"difficulty\": \"").append(entry.difficulty()).append("\",\n");
        sb.append("  \"docCategory\": \"").append(entry.docCategory()).append("\"\n");
        sb.append("}");
        return sb.toString();
    }

    private static void jsonField(StringBuilder sb, String key, String val, int indent) {
        indent(sb, indent);
        sb.append("\"").append(key).append("\": \"").append(escape(val)).append("\",\n");
    }

    private static void jsonStrList(StringBuilder sb, String key, List<String> list, int indent) {
        indent(sb, indent);
        sb.append("\"").append(key).append("\": [");
        for (int i = 0; i < list.size(); i++) {
            sb.append("\"").append(escape(list.get(i))).append("\"");
            if (i < list.size() - 1) sb.append(", ");
        }
        sb.append("],\n");
    }

    private static void jsonScoredList(StringBuilder sb, String key, List<ScoredRecord> list, int indent) {
        indent(sb, indent);
        sb.append("\"").append(key).append("\": [\n");
        for (int i = 0; i < list.size(); i++) {
            var r = list.get(i);
            indent(sb, indent + 1);
            sb.append("{\"rank\": ").append(i + 1)
                    .append(", \"id\": \"").append(escape(r.id()))
                    .append("\", \"score\": ").append(String.format("%.6f", r.score()))
                    .append("}");
            if (i < list.size() - 1) sb.append(",");
            sb.append("\n");
        }
        indent(sb, indent);
        sb.append("],\n");
    }

    private static void jsonRerankMig(StringBuilder sb, String key, List<RerankMigration> list, int indent) {
        indent(sb, indent);
        sb.append("\"").append(key).append("\": [\n");
        for (int i = 0; i < list.size(); i++) {
            var m = list.get(i);
            indent(sb, indent + 1);
            sb.append("{\"id\": \"").append(escape(m.id()))
                    .append("\", \"beforeRank\": ").append(m.beforeRank())
                    .append(", \"afterRank\": ").append(m.afterRank())
                    .append(", \"beforeScore\": ").append(String.format("%.6f", m.beforeScore()))
                    .append(", \"afterScore\": ").append(String.format("%.6f", m.afterScore()))
                    .append("}");
            if (i < list.size() - 1) sb.append(",");
            sb.append("\n");
        }
        indent(sb, indent);
        sb.append("],\n");
    }

    private static void indent(StringBuilder sb, int level) {
        sb.append("  ".repeat(Math.max(0, level)));
    }

    private static String escape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
    }

    public static String toMarkdown(ReplayEntry entry) {
        StringBuilder sb = new StringBuilder();
        sb.append("## Retrieval Replay: ").append(entry.queryId()).append("\n\n");
        sb.append("**Query**: ").append(entry.queryText()).append("\n\n");
        sb.append("**Category**: ").append(entry.category()).append(" | **Difficulty**: ")
                .append(entry.difficulty()).append(" | **DocCategory**: ").append(entry.docCategory()).append("\n\n");

        sb.append("### Golden Evidence\n\n");
        for (String f : entry.goldenEvidence())
            sb.append("- ").append(f).append("\n");
        sb.append("\n**Indexed**: ").append(entry.indexedFragmentCount()).append("/").append(entry.totalFragmentCount()).append("\n\n");

        appendScoredMdTable(sb, "BM25 Candidates (top-" + entry.bm25Candidates().size() + ")", entry.bm25Candidates(), entry.goldenEvidence());
        appendScoredMdTable(sb, "Dense Candidates (top-" + entry.denseCandidates().size() + ")", entry.denseCandidates(), entry.goldenEvidence());
        appendScoredMdTable(sb, "RRF Fusion Candidates (top-" + entry.rrfCandidates().size() + ")", entry.rrfCandidates(), entry.goldenEvidence());

        if (!entry.rerankMigration().isEmpty()) {
            sb.append("### Rerank Migration\n\n");
            sb.append("| ID | Before Rank | Before Score | After Rank | After Score |\n");
            sb.append("|---|---|---|---|---|\n");
            for (var m : entry.rerankMigration()) {
                sb.append("| ").append(m.id()).append(" | ").append(m.beforeRank())
                        .append(" | ").append(String.format("%.4f", m.beforeScore()))
                        .append(" | ").append(m.afterRank())
                        .append(" | ").append(String.format("%.4f", m.afterScore())).append(" |\n");
            }
            sb.append("\n");
        }

        sb.append("### S2B Decision\n\n").append(entry.s2bDecision()).append("\n\n");

        sb.append("### Final Top-").append(entry.finalTopK().size()).append("\n\n");
        sb.append("| Rank | ID | Score | HasGolden |\n");
        sb.append("|---|---|---|---|\n");
        for (int i = 0; i < entry.finalTopK().size(); i++) {
            var p = entry.finalTopK().get(i);
            boolean has = entry.goldenEvidence().stream().anyMatch(f -> p.content().contains(f));
            sb.append("| ").append(i + 1).append(" | ").append(p.id())
                    .append(" | ").append(String.format("%.4f", p.score()))
                    .append(" | ").append(has ? "YES" : "no").append(" |\n");
        }
        sb.append("\n");

        sb.append("### Failure Attribution\n\n");
        sb.append("**").append(entry.attribution() != null ? entry.attribution().name() : "NONE (all fragments found)").append("**");
        sb.append(": ").append(entry.attributionDetail()).append("\n\n");

        return sb.toString();
    }

    private static void appendScoredMdTable(StringBuilder sb, String title, List<ScoredRecord> list, List<String> fragments) {
        sb.append("### ").append(title).append("\n\n");
        sb.append("| Rank | ID | Score | HasGolden |\n");
        sb.append("|---|---|---|---|\n");
        for (int i = 0; i < list.size(); i++) {
            var r = list.get(i);
            boolean has = fragments.stream().anyMatch(f -> r.content().contains(f));
            sb.append("| ").append(i + 1).append(" | ").append(truncateId(r.id()))
                    .append(" | ").append(String.format("%.4f", r.score()))
                    .append(" | ").append(has ? "YES" : "no").append(" |\n");
        }
        sb.append("\n");
    }

    private static String truncateId(String id) {
        if (id == null) return "";
        return id.length() > 40 ? id.substring(0, 40) + "..." : id;
    }

    public static String buildFailureMatrix(List<ReplayEntry> entries, int totalQueries) {
        Map<FailureAttribution, Integer> counts = new LinkedHashMap<>();
        for (var attr : FailureAttribution.values()) counts.put(attr, 0);
        for (var e : entries) {
            if (e.attribution() != null) counts.merge(e.attribution(), 1, Integer::sum);
        }

        var layerMap = Map.of(
                "Parsing", List.of(FailureAttribution.SOURCE_NOT_PARSED),
                "Chunking", List.of(FailureAttribution.SOURCE_REJECTED_BY_QUALITY_GATE, FailureAttribution.GOLD_EVIDENCE_FRAGMENTED),
                "Indexing", List.of(FailureAttribution.GOLD_EVIDENCE_NOT_INDEXED),
                "Lexical", List.of(FailureAttribution.LEXICAL_MISS),
                "Dense", List.of(FailureAttribution.DENSE_MISS),
                "Fusion", List.of(FailureAttribution.FUSION_DEMOTED),
                "Rerank", List.of(FailureAttribution.RERANK_DEMOTED, FailureAttribution.DIVERSITY_SUPPRESSED),
                "S2B", List.of(FailureAttribution.PARENT_EXPANSION_ERROR)
        );

        StringBuilder sb = new StringBuilder();
        sb.append("# Retrieval Failure Matrix\n\n");
        sb.append("| Layer | Failures | Total Queries | Failure % |\n");
        sb.append("|---|---|---|---|\n");

        for (var e : layerMap.entrySet()) {
            int f = 0;
            for (var attr : e.getValue()) f += counts.getOrDefault(attr, 0);
            double pct = totalQueries > 0 ? 100.0 * f / totalQueries : 0;
            sb.append("| ").append(e.getKey()).append(" | ").append(f)
                    .append(" | ").append(totalQueries)
                    .append(" | ").append(String.format("%.1f%%", pct)).append(" |\n");
        }
        sb.append("\n");
        sb.append("### Notes\n\n");
        sb.append("- TOPK_TRUNCATED: ").append(counts.getOrDefault(FailureAttribution.TOPK_TRUNCATED, 0))
                .append("  queries (configuration issue, not a layer failure)\n");
        sb.append("- GOLDEN_LABEL_ERROR: ").append(counts.getOrDefault(FailureAttribution.GOLDEN_LABEL_ERROR, 0))
                .append("  queries (test data issue)\n");
        sb.append("- UNKNOWN: ").append(counts.getOrDefault(FailureAttribution.UNKNOWN, 0))
                .append("  queries\n\n");

        return sb.toString();
    }
}