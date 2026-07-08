package com.winning.ihs.agentrt.rag.retrieve;

import com.winning.ihs.agentrt.rag.api.KnowledgePassage;
import com.winning.ihs.agentrt.rag.api.RagQuery;
import com.winning.ihs.agentrt.rag.api.RetrieveMode;
import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.spi.*;
import com.winning.ihs.agentrt.rag.store.PgVectorStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;

import static java.util.stream.Collectors.toMap;

public class RetrievalPipeline {

    private static final Logger log = LoggerFactory.getLogger(RetrievalPipeline.class);

    /** 专用检索线程池（daemon 线程，超时 30s，避免 commonPool 耗尽）。 */
    private static final ExecutorService RETRIEVAL_EXECUTOR = Executors.newFixedThreadPool(4, r -> {
        var t = new Thread(r, "rag-retrieval");
        t.setDaemon(true);
        return t;
    });
    private static final long RETRIEVAL_TIMEOUT_MS = 30_000;

    private final RagEmbedder embedder;
    private final RagVectorStore vectorStore;
    private final RagLexicalRetriever lexicalRetriever;
    private final RagReranker reranker;
    private final RagProperties properties;
    private final QueryTransformer queryTransformer;

    public RetrievalPipeline(RagEmbedder embedder, RagVectorStore vectorStore,
                             RagLexicalRetriever lexicalRetriever, RagReranker reranker,
                             RagProperties properties, QueryTransformer queryTransformer) {
        this.embedder = embedder;
        this.vectorStore = vectorStore;
        this.lexicalRetriever = lexicalRetriever;
        this.reranker = reranker;
        this.properties = properties;
        this.queryTransformer = queryTransformer;
    }

    public List<KnowledgePassage> execute(RagQuery query) {
        String queryText = query.query();
        if (queryText == null || queryText.isEmpty()) return List.of();

        if (properties.getSearch().getQueryTransform().isEnabled() && queryTransformer != null) {
            String transformed = queryTransformer.transform(queryText);
            if (!transformed.equals(queryText)) {
                log.debug("RAG query transformed: '{}' -> '{}'", queryText, transformed);
                queryText = transformed;
            }
        }

        final String searchQuery = queryText;
        RetrieveMode mode = query.mode() != null ? query.mode() : resolveMode();
        int topK = query.topK() > 0 ? query.topK() : properties.getTopK();
        double minScore = query.minScore() >= 0 ? query.minScore() : properties.getMinScore();
        String scope = query.workspaceScope() != null ? query.workspaceScope() : "";
        String collection = query.collection() != null ? query.collection() : "default";
        Map<String, String> filters = query.filters() != null ? query.filters() : Map.of();
        int fetchK = topK * 3;

        List<ScoredRecord> candidates;
        boolean usedRrf = false;

        if (mode == RetrieveMode.VECTOR_ONLY) {
            candidates = vectorSearch(searchQuery, fetchK, scope, collection, filters);
        } else {
            // Hybrid
            List<ScoredRecord> vectorResults;
            List<ScoredRecord> lexicalResults;
            try {
                var vf = java.util.concurrent.CompletableFuture.supplyAsync(
                        () -> vectorSearch(searchQuery, fetchK, scope, collection, filters),
                        RETRIEVAL_EXECUTOR)
                        .orTimeout(RETRIEVAL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                        .exceptionally(ex -> { log.warn("Vector search failed: {}, fallback to BM25", ex.getMessage()); return List.of(); });
                var lf = java.util.concurrent.CompletableFuture.supplyAsync(
                        () -> lexicalRetriever.search(searchQuery, List.of(), fetchK, filters, scope, collection),
                        RETRIEVAL_EXECUTOR)
                        .orTimeout(RETRIEVAL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                        .exceptionally(ex -> { log.warn("Lexical search failed: {}", ex.getMessage()); return List.of(); });
                vectorResults = vf.join();
                lexicalResults = lf.join();
            } catch (Exception e) {
                log.warn("RAG parallel retrieval interrupted, falling back to serial", e);
                vectorResults = vectorSearch(searchQuery, fetchK, scope, collection, filters);
                lexicalResults = lexicalRetriever.search(searchQuery, List.of(), fetchK, filters, scope, collection);
            }

            if (vectorResults.isEmpty() && lexicalResults.isEmpty()) {
                log.debug("RAG: no results from either lane for query='{}'", searchQuery);
                return List.of();
            }
            if (vectorResults.isEmpty()) {
                candidates = lexicalResults;
                log.info("RAG: vector lane empty, fallback to bm25_only mode");
            } else if (lexicalResults.isEmpty()) {
                candidates = vectorResults;
            } else {
                candidates = rrfFuse(vectorResults, lexicalResults);
                usedRrf = true;
            }
        }

        // Rerank
        if (mode == RetrieveMode.HYBRID_RERANK && !candidates.isEmpty()) {
            try {
                candidates = reranker.rerank(searchQuery, candidates, topK);
            } catch (Exception e) {
                log.warn("Rerank failed for query='{}': {}", searchQuery, e.getMessage());
            }
        }

        final boolean rrfUsed = usedRrf;
        final double scoreThreshold = minScore;
        var results = candidates.stream()
                .filter(r -> {
                    if (r == null || r.content() == null) return false;
                    return rrfUsed || r.score() >= scoreThreshold;
                })
                .sorted(Comparator.comparingDouble(ScoredRecord::score).reversed())
                .limit(topK)
                .map(r -> new KnowledgePassage(r.id(), r.docId(), r.content(), r.score(), r.metadata(), r.sourceUri()))
                .collect(Collectors.toList());

        // small-to-big 父块扩展：展开到相邻 chunk
        if (properties.getSearch().getSmallToBig().isEnabled() && !results.isEmpty()) {
            results = expandToAdjacentChunks(results, scope, collection);
        }

        log.debug("RAG retrieval: mode={} query='{}' -> {} results (candidates={})",
                mode, query.query().length() > 50 ? query.query().substring(0, 50) + "..." : query.query(),
                results.size(), candidates.size());
        return results;
    }

    private List<ScoredRecord> vectorSearch(String query, int limit, String scope, String collection,
                                            Map<String, String> filters) {
        try {
            float[] vec = embedder.embed(query);
            return vectorStore.search(vec, limit, filters, scope, collection);
        } catch (Exception e) {
            log.warn("Vector search error: {}", e.getMessage());
            return List.of();
        }
    }

    /** RRF (Reciprocal Rank Fusion) — 实例版（双路融合）。 */
    private List<ScoredRecord> rrfFuse(List<ScoredRecord> vector, List<ScoredRecord> lexical) {
        return rrfFuse(List.of(vector, lexical), new double[]{1.0, 1.0});
    }

    /** RRF (Reciprocal Rank Fusion) — 静态版（多路融合 + 权重，供测试）。 */
    static List<ScoredRecord> rrfFuse(List<List<ScoredRecord>> lanes, double[] weights) {
        Map<String, Double> scores = new LinkedHashMap<>();
        Map<String, ScoredRecord> combined = new LinkedHashMap<>();
        double k = 60.0;
        for (int li = 0; li < lanes.size(); li++) {
            var lane = lanes.get(li);
            if (lane == null) continue;
            double w = (weights != null && li < weights.length) ? weights[li] : 1.0;
            for (int i = 0; i < lane.size(); i++) {
                var r = lane.get(i);
                scores.merge(r.id(), w / (k + i + 1), Double::sum);
                combined.putIfAbsent(r.id(), r);
            }
        }
        return scores.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .map(e -> {
                    var r = combined.get(e.getKey());
                    return new ScoredRecord(r.id(), r.docId(), r.content(), e.getValue(), r.metadata(), r.sourceUri());
                }).collect(Collectors.toList());
    }

    private RetrieveMode resolveMode() {
        return switch (properties.getDefaultMode().toLowerCase()) {
            case "vector_only" -> RetrieveMode.VECTOR_ONLY;
            case "hybrid_rerank" -> RetrieveMode.HYBRID_RERANK;
            default -> RetrieveMode.HYBRID;
        };
    }

    /** small-to-big 父块扩展：先用 parent-child mergeByParent，fallback 到 seq-adjacent。 */
    private List<KnowledgePassage> expandToAdjacentChunks(List<KnowledgePassage> hits,
                                                           String scope, String collection) {
        // 先尝试 parent-child mergeByParent（hierarchical 路径）
        if (properties.getSearch().getSmallToBig().isEnabled()) {
            List<KnowledgePassage> merged = mergeByParent(hits, scope, collection);
            if (merged != null) return merged;
        }

        int adj = properties.getSearch().getSmallToBig().getAdjacentCount();
        if (adj <= 0) return hits;

        // 原 seq-adjacent 兜底（legacy 数据或无 parent_id）
        List<KnowledgePassage> expanded = new ArrayList<>();
        for (var hit : hits) {
            String chunkId = hit.id();
            int hashIdx = chunkId.lastIndexOf('#');
            if (hashIdx < 0) { expanded.add(hit); continue; }
            String docId = chunkId.substring(0, hashIdx);
            int seq;
            try { seq = Integer.parseInt(chunkId.substring(hashIdx + 1)); }
            catch (NumberFormatException e) { expanded.add(hit); continue; }

            List<Chunk> neighbors = vectorStore.getAdjacentChunks(docId, seq, adj, scope, collection);
            if (neighbors.isEmpty()) { expanded.add(hit); continue; }

            StringBuilder sb = new StringBuilder();
            for (var n : neighbors) sb.append(n.content()).append("\n");
            sb.append(hit.content());
            expanded.add(new KnowledgePassage(hit.id(), hit.docId(), sb.toString(),
                    hit.score(), hit.metadata(), hit.sourceUri()));
        }
        log.debug("smallToBig: expanded {} hits (adj={})", expanded.size(), adj);
        return expanded;
    }

    /** parent-child mergeByParent：同一 parent 命中 ≥2 个 sibling child 且覆盖率 ≥30% 时，
     * 用 parent chunk 替换碎片化 children。无 parent_id 数据返回 null 触发 seq-adjacent 兜底。 */
    List<KnowledgePassage> mergeByParent(List<KnowledgePassage> hits,
                                                  String scope, String collection) {
        boolean hasParent = false;
        for (var h : hits) {
            if (h.metadata() != null && h.metadata().containsKey("parentChunkId")) {
                hasParent = true;
                break;
            }
        }
        if (!hasParent) return null;

        // Group hits by parentChunkId
        Map<String, List<KnowledgePassage>> byParent = new LinkedHashMap<>();
        for (var h : hits) {
            String parentId = h.metadata() != null ? h.metadata().get("parentChunkId") : null;
            if (parentId == null || parentId.isEmpty()) {
                byParent.computeIfAbsent("__no_parent__", k -> new ArrayList<>()).add(h);
            } else {
                byParent.computeIfAbsent(parentId, k -> new ArrayList<>()).add(h);
            }
        }

        List<KnowledgePassage> result = new ArrayList<>();
        int mergedParents = 0;
        int replacedChildren = 0;
        for (var entry : byParent.entrySet()) {
            if ("__no_parent__".equals(entry.getKey())) {
                result.addAll(entry.getValue());
                continue;
            }
            String parentId = entry.getKey();
            List<KnowledgePassage> siblings = entry.getValue();

            if (siblings.size() < 2) {
                result.addAll(siblings);
                continue;
            }

            // Get parent chunk to check children count
            VectorRecord parent = vectorStore.getChunkById(parentId, scope, collection);
            if (parent == null) {
                result.addAll(siblings);
                continue;
            }

            // Parse children_ids
            String childrenJson = parent.childrenChunkIds();
            List<String> allChildren = parseJsonStringArray(childrenJson);
            if (allChildren.isEmpty()) {
                result.addAll(siblings);
                continue;
            }

            // Coverage check: ≥30% of children hit
            double coverage = (double) siblings.size() / allChildren.size();
            if (coverage >= 0.3) {
                Map<String, String> parentMeta = parent.metadata();
                if (parentMeta == null) parentMeta = new LinkedHashMap<>();
                result.add(new KnowledgePassage(
                        parent.id(), parent.docId(), parent.content(),
                        siblings.get(0).score(), parentMeta, parent.sourceUri()
                ));
                mergedParents++;
                replacedChildren += siblings.size();
            } else {
                result.addAll(siblings);
            }
        }

        // Filter out header/footer chunks unless explicitly requested
        result.removeIf(p -> {
            if (p.metadata() == null) return false;
            String role = p.metadata().get("blockRole");
            return "header".equals(role) || "footer".equals(role);
        });

        log.info("mergeByParent: {} hits -> {} hits (merged {} parents, replaced {} children)", hits.size(), result.size(), mergedParents, replacedChildren);
        return result;
    }

    private List<String> parseJsonStringArray(String json) {
        if (json == null || json.isBlank() || "[]".equals(json)) return List.of();
        List<String> result = new ArrayList<>();
        try {
            String inner = json.trim();
            if (inner.startsWith("[") && inner.endsWith("]")) {
                inner = inner.substring(1, inner.length() - 1);
            }
            for (String s : inner.split(",")) {
                s = s.trim().replaceAll("^\"|\"$", "");
                if (!s.isEmpty()) result.add(s);
            }
        } catch (Exception e) {
            log.debug("parseJsonStringArray failed: {}", e.getMessage());
        }
        return result;
    }
}
