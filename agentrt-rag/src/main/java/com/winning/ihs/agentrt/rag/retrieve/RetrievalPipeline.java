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
}
