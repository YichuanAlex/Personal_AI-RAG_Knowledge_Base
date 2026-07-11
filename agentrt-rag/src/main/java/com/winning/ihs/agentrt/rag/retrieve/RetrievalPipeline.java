package com.winning.ihs.agentrt.rag.retrieve;

import com.winning.ihs.agentrt.rag.api.*;
import com.winning.ihs.agentrt.rag.api.DebugRetrieveResult.DebugCandidate;
import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.spi.Chunk;
import com.winning.ihs.agentrt.rag.spi.DiversityPooler;
import com.winning.ihs.agentrt.rag.spi.EvidenceSelector;
import com.winning.ihs.agentrt.rag.spi.GroundedAnswerService;
import com.winning.ihs.agentrt.rag.spi.RagEmbedder;
import com.winning.ihs.agentrt.rag.spi.RagLexicalRetriever;
import com.winning.ihs.agentrt.rag.spi.RagReranker;
import com.winning.ihs.agentrt.rag.spi.RagVectorStore;
import com.winning.ihs.agentrt.rag.spi.ScoredRecord;
import com.winning.ihs.agentrt.rag.spi.VectorRecord;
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
    private final QueryPlanner queryPlanner;
    private final DiversityPooler diversityPooler;
    private final EvidenceSelector evidenceSelector;
    private final GroundedAnswerService groundedAnswerService;

    public RetrievalPipeline(RagEmbedder embedder, RagVectorStore vectorStore,
                             RagLexicalRetriever lexicalRetriever, RagReranker reranker,
                             RagProperties properties, QueryTransformer queryTransformer) {
        this(embedder, vectorStore, lexicalRetriever, reranker, properties, queryTransformer,
                new QueryPlanner(), new NoopDiversityPooler(),
                new NoopEvidenceSelector(), new NoopGroundedAnswerService());
    }

    public RetrievalPipeline(RagEmbedder embedder, RagVectorStore vectorStore,
                             RagLexicalRetriever lexicalRetriever, RagReranker reranker,
                             RagProperties properties, QueryTransformer queryTransformer,
                             QueryPlanner queryPlanner, DiversityPooler diversityPooler,
                             EvidenceSelector evidenceSelector, GroundedAnswerService groundedAnswerService) {
        this.embedder = embedder;
        this.vectorStore = vectorStore;
        this.lexicalRetriever = lexicalRetriever;
        this.reranker = reranker;
        this.properties = properties;
        this.queryTransformer = queryTransformer;
        this.queryPlanner = queryPlanner;
        this.diversityPooler = diversityPooler;
        this.evidenceSelector = evidenceSelector;
        this.groundedAnswerService = groundedAnswerService;
    }

    public List<KnowledgePassage> execute(RagQuery query) {
        StageCollector stages = query.debugMode() ? new StageCollector() : null;
        return executeInternal(query, stages);
    }

    private List<KnowledgePassage> executeInternal(RagQuery query, StageCollector stages) {
        String queryText = query.query();
        if (queryText == null || queryText.isEmpty()) return List.of();

        // Query Planner
        QueryPlan plan;
        if (properties.getQueryPlanner().isEnabled() && queryPlanner != null) {
            plan = queryPlanner.plan(query);
            if (stages != null) stages.add("queryPlan", plan);
        } else {
            plan = QueryPlan.passThrough(query.mode() != null ? query.mode() : resolveMode());
        }

        // Query Transformer
        String searchQuery = queryText;
        if (properties.getSearch().getQueryTransform().isEnabled() && queryTransformer != null) {
            String transformed = queryTransformer.transform(queryText);
            if (!transformed.equals(queryText)) {
                log.debug("RAG query transformed: '{}' -> '{}'", queryText, transformed);
                searchQuery = transformed;
            }
        }

        final String finalSearchQuery = searchQuery;
        final long tStart = System.currentTimeMillis();
        RetrieveMode mode = plan.retrieveMode();
        // BM25_ONLY 为 LEXICAL_ONLY 的 deprecated alias，统一按 lexical-only 处理
        boolean lexicalOnly = (mode == RetrieveMode.LEXICAL_ONLY || mode == RetrieveMode.BM25_ONLY);
        int topK = query.topK() > 0 ? query.topK() : properties.getTopK();
        double minScore = query.minScore() >= 0 ? query.minScore() : properties.getMinScore();
        String scope = query.workspaceScope() != null ? query.workspaceScope() : "";
        String collection = query.collection() != null ? query.collection() : "default";
        Map<String, String> filters = !plan.filters().isEmpty() ? plan.filters()
                : (query.filters() != null ? query.filters() : Map.of());
        int configuredDepth = properties.getRetrieval().getCandidateDepth();
        int fetchK = configuredDepth > 0 ? configuredDepth : topK * 3;

        List<ScoredRecord> vectorResults = null;
        List<ScoredRecord> lexicalResults = null;
        List<ScoredRecord> candidates;
        boolean usedRrf = false;
        Map<String, double[]> rrfContrib = new LinkedHashMap<>();
        long denseLatMs = 0, lexicalLatMs = 0;

        if (mode == RetrieveMode.VECTOR_ONLY) {
            long s = System.currentTimeMillis();
            candidates = vectorSearch(finalSearchQuery, fetchK, scope, collection, filters);
            denseLatMs = System.currentTimeMillis() - s;
            vectorResults = candidates;
            lexicalResults = List.of();
        } else if (lexicalOnly) {
            long s = System.currentTimeMillis();
            candidates = lexicalRetriever.search(finalSearchQuery, List.of(), fetchK, filters, scope, collection);
            lexicalLatMs = System.currentTimeMillis() - s;
            vectorResults = List.of();
            lexicalResults = candidates;
        } else {
            long[] dLat = {0}, lLat = {0};
            try {
                var vf = CompletableFuture.supplyAsync(() -> {
                            long s = System.currentTimeMillis();
                            try { return vectorSearch(finalSearchQuery, fetchK, scope, collection, filters); }
                            finally { dLat[0] = System.currentTimeMillis() - s; }
                        }, RETRIEVAL_EXECUTOR)
                        .orTimeout(RETRIEVAL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                        .exceptionally(ex -> { log.warn("Vector search failed: {}, fallback to lexical", ex.getMessage()); return List.of(); });
                var lf = CompletableFuture.supplyAsync(() -> {
                            long s = System.currentTimeMillis();
                            try { return lexicalRetriever.search(finalSearchQuery, List.of(), fetchK, filters, scope, collection); }
                            finally { lLat[0] = System.currentTimeMillis() - s; }
                        }, RETRIEVAL_EXECUTOR)
                        .orTimeout(RETRIEVAL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                        .exceptionally(ex -> { log.warn("Lexical search failed: {}", ex.getMessage()); return List.of(); });
                vectorResults = vf.join();
                lexicalResults = lf.join();
            } catch (Exception e) {
                log.warn("RAG parallel retrieval interrupted, falling back to serial", e);
                vectorResults = vectorSearch(finalSearchQuery, fetchK, scope, collection, filters);
                lexicalResults = lexicalRetriever.search(finalSearchQuery, List.of(), fetchK, filters, scope, collection);
            }
            denseLatMs = dLat[0];
            lexicalLatMs = lLat[0];

            if (vectorResults.isEmpty() && lexicalResults.isEmpty()) {
                log.debug("RAG: no results from either lane for query='{}'", finalSearchQuery);
                if (stages != null) {
                    stages.add("denseCandidates", toDebugCandidates(vectorResults));
                    stages.add("lexicalCandidates", toDebugCandidates(lexicalResults));
                    stages.add("bm25Candidates", toDebugCandidates(lexicalResults)); // deprecated alias, 兼容旧前端
                    stages.add("rrfCandidates", toDebugCandidates(List.of()));
                }
                return List.of();
            }
            if (vectorResults.isEmpty()) {
                candidates = lexicalResults;
                log.info("RAG: dense lane empty, fallback to lexical_only (PG_FTS)");
            } else if (lexicalResults.isEmpty()) {
                candidates = vectorResults;
                log.info("RAG: lexical(PG_FTS) lane empty, fallback to vector_only");
            } else {
                candidates = rrfFuse(vectorResults, lexicalResults, rrfContrib);
                usedRrf = true;
            }
        }

        List<ScoredRecord> rrfSnapshot = candidates;
        if (stages != null) {
            stages.add("denseCandidates", toDebugCandidates(vectorResults));
            stages.add("lexicalCandidates", toDebugCandidates(lexicalResults));
            stages.add("bm25Candidates", toDebugCandidates(lexicalResults)); // deprecated alias
            stages.add("rrfCandidates", toDebugCandidates(candidates));
        }

        // Diversity Pooling
        if (properties.getDiversity().isEnabled() && diversityPooler != null && !candidates.isEmpty()) {
            var opts = new DiversityPooler.DiversityOpts(
                    properties.getDiversity().getMaxPerParent(),
                    properties.getDiversity().getMaxPerDoc());
            candidates = diversityPooler.pool(plan, candidates, opts);
            if (stages != null) stages.add("diversityPooled", candidates);
        }

        // Rerank —— 真实状态: ACTIVE / DEGRADED / DISABLED
        String rerankStatus = RetrievalTrace.RerankStat.DISABLED;
        int rerankInput = 0, rerankOutput = 0;
        long rerankLatMs = 0;
        List<ScoredRecord> rerankSnapshot = null;
        if (mode == RetrieveMode.HYBRID_RERANK && !candidates.isEmpty()) {
            rerankInput = candidates.size();
            if (reranker == null || reranker instanceof NoopReranker) {
                // 请求了重排但运行时是 Noop —— 明确降级，禁止 UI 谎称 RERANKED
                rerankStatus = RetrievalTrace.RerankStat.DEGRADED;
                log.warn("Rerank requested (HYBRID_RERANK) but runtime reranker is Noop -> RERANK_DEGRADED");
            } else {
                try {
                    long s = System.currentTimeMillis();
                    candidates = reranker.rerank(finalSearchQuery, candidates, topK);
                    rerankLatMs = System.currentTimeMillis() - s;
                    rerankStatus = RetrievalTrace.RerankStat.ACTIVE;
                    rerankSnapshot = candidates;
                    rerankOutput = candidates.size();
                    if (stages != null) stages.add("reranked", candidates);
                } catch (Exception e) {
                    rerankStatus = RetrievalTrace.RerankStat.DEGRADED;
                    log.warn("Rerank failed for query='{}': {} -> RERANK_DEGRADED", finalSearchQuery, e.getMessage());
                }
            }
        }

        final boolean rrfUsed = usedRrf;
        final double scoreThreshold = minScore;
        var results = candidates.stream()
                .filter(r -> {
                    if (r == null || r.content() == null) return false;
                    // A4 检索策略: statement-aware Parent(章节上下文块)不参与 primary 候选竞争,
                    // 仅作为 small-to-big / 上下文目标(经 getChunkById 解析)。避免 Parent 与其 Evidence Child 层级重复占位。
                    if (isEvidenceParent(r.metadata())) return false;
                    return rrfUsed || r.score() >= scoreThreshold;
                })
                .sorted(Comparator.comparingDouble(ScoredRecord::score).reversed())
                .limit(topK)
                .map(r -> new KnowledgePassage(r.id(), r.docId(), r.content(), r.score(), r.metadata(), r.sourceUri()))
                .collect(Collectors.toList());

        List<KnowledgePassage> preS2b = results;

        // small-to-big 父块扩展 —— 真实状态: ACTIVE / ACTIVE_BUT_NOT_TRIGGERED / DISABLED
        String s2bStatus = RetrievalTrace.SmallToBigStat.DISABLED;
        int expandedParents = 0;
        if (properties.getSearch().getSmallToBig().isEnabled()) {
            if (!results.isEmpty()) {
                int[] mergedOut = {0};
                results = expandToAdjacentChunks(results, scope, collection, mergedOut);
                expandedParents = mergedOut[0];
                if (stages != null) stages.add("parentExpanded", results);
            }
            s2bStatus = expandedParents > 0
                    ? RetrievalTrace.SmallToBigStat.ACTIVE
                    : RetrievalTrace.SmallToBigStat.NOT_TRIGGERED;
        }

        // RetrievalTrace —— 只在 debug 模式构建，反映"实际执行"
        if (stages != null) {
            RetrievalTrace trace = buildTrace(finalSearchQuery, mode, topK,
                    vectorResults, denseLatMs, lexicalResults, lexicalLatMs,
                    rrfSnapshot, rrfContrib, usedRrf,
                    rerankSnapshot, rerankStatus, rerankInput, rerankOutput, rerankLatMs,
                    preS2b, results, s2bStatus, expandedParents,
                    System.currentTimeMillis() - tStart);
            stages.add("retrievalTrace", trace);
        }

        log.debug("RAG retrieval: mode={} query='{}' -> {} results (candidates={}, rerank={}, s2b={})",
                mode, query.query().length() > 50 ? query.query().substring(0, 50) + "..." : query.query(),
                results.size(), rrfSnapshot.size(), rerankStatus, s2bStatus);
        log.info("RAG retrieval done: mode={} results={} denseLat={}ms lexicalLat={}ms totalLat={}ms rrf={} rerank={} s2b={}",
                mode, results.size(), denseLatMs, lexicalLatMs, System.currentTimeMillis() - tStart,
                usedRrf ? "fused" : "skipped", rerankStatus, s2bStatus);
        return results;
    }

    /** 调试执行：返回完整中间态。 */
    public DebugRetrieveResult executeDebug(RagQuery query) {
        StageCollector stages = new StageCollector();
        List<KnowledgePassage> finalPassages = executeInternal(query, stages);

        QueryPlan plan = stages.stages.stream()
                .filter(s -> "queryPlan".equals(s.stageName()))
                .findFirst()
                .map(s -> (QueryPlan) s.data())
                .orElse(QueryPlan.passThrough(query.mode() != null ? query.mode() : resolveMode()));

        // Evidence Selection (if enabled)
        List<EvidenceSelection> selectedEvidence = List.of();
        if (properties.getEvidence().isEnabled() && evidenceSelector != null && !finalPassages.isEmpty()) {
            var opts = new EvidenceSelector.EvidenceOpts(
                    properties.getEvidence().getMaxSentences(),
                    properties.getEvidence().getMinRelevance());
            selectedEvidence = evidenceSelector.select(plan, finalPassages, opts);
            stages.add("selectedEvidence", selectedEvidence);
        }

        // Evidence Packet
        List<Citation> citations = selectedEvidence.stream()
                .map(e -> new Citation(e.passageId(), e.docId(), e.content(), null))
                .toList();
        EvidencePacket packet = new EvidencePacket(plan, selectedEvidence, citations);
        stages.add("evidencePacket", packet);

        // Grounded Answer
        GroundedAnswer answer = null;
        if (properties.getGroundedAnswer().isEnabled() && groundedAnswerService != null) {
            answer = groundedAnswerService.answer(packet);
            stages.add("groundedAnswer", answer);
        }

        stages.add("finalPassages", finalPassages);
        return new DebugRetrieveResult(plan, stages.stages);
    }

    // ==================== 原有私有方法（不变） ====================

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

    /** 实例入口：从配置读取 denseWeight/lexicalWeight/k（修复历史 [1.0,1.0] 死配置）。 */
    private List<ScoredRecord> rrfFuse(List<ScoredRecord> vector, List<ScoredRecord> lexical,
                                       Map<String, double[]> contribOut) {
        var rrf = properties.getSearch().getRrf();
        return rrfFuse(List.of(vector, lexical),
                new double[]{rrf.getDenseWeight(), rrf.getLexicalWeight()}, rrf.getK(), contribOut);
    }

    /** 兼容旧签名（k=60，无贡献输出），仅供既有单测使用。 */
    static List<ScoredRecord> rrfFuse(List<List<ScoredRecord>> lanes, double[] weights) {
        return rrfFuse(lanes, weights, 60.0, null);
    }

    /**
     * 加权 RRF 融合。score(id) = Σ_lane w_lane / (k + rank_lane)。
     * @param contribOut 非空时写入每个 id 的分路贡献 [denseContribution, lexicalContribution]（按 lane 顺序）。
     */
    static List<ScoredRecord> rrfFuse(List<List<ScoredRecord>> lanes, double[] weights, double k,
                                      Map<String, double[]> contribOut) {
        Map<String, Double> scores = new LinkedHashMap<>();
        Map<String, ScoredRecord> combined = new LinkedHashMap<>();
        for (int li = 0; li < lanes.size(); li++) {
            var lane = lanes.get(li);
            if (lane == null) continue;
            double w = (weights != null && li < weights.length) ? weights[li] : 1.0;
            for (int i = 0; i < lane.size(); i++) {
                var r = lane.get(i);
                double contribution = w / (k + i + 1);
                scores.merge(r.id(), contribution, Double::sum);
                combined.putIfAbsent(r.id(), r);
                if (contribOut != null) {
                    double[] c = contribOut.computeIfAbsent(r.id(), x -> new double[lanes.size()]);
                    if (li < c.length) c[li] = contribution;
                }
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
        return switch (properties.getSearch().getFallbackMode()) {
            case "vector_only" -> RetrieveMode.VECTOR_ONLY;
            case "lexical_only", "bm25_only" -> RetrieveMode.LEXICAL_ONLY;
            case "hybrid_rerank" -> RetrieveMode.HYBRID_RERANK;
            default -> RetrieveMode.HYBRID;
        };
    }

    private List<KnowledgePassage> expandToAdjacentChunks(List<KnowledgePassage> hits,
                                                           String scope, String collection, int[] mergedOut) {
        if (properties.getSearch().getSmallToBig().isEnabled()) {
            List<KnowledgePassage> merged = mergeByParent(hits, scope, collection, mergedOut);
            if (merged != null) return merged;
        }

        int adj = properties.getSearch().getSmallToBig().getAdjacentCount();
        if (adj <= 0) return hits;

        // 层级文档(chunk 带 headingPath/chunkLevel/parentChunkId)不做 legacy 相邻块 prepend：
        // 它会把邻块内容拼进证据 chunk 的 hero 位置, 污染 reranker 已选中的答案段并静默打乱排序。
        // 层级文档的父/上下文扩展只经 mergeByParent。相邻 prepend 仅保留给无结构的扁平文档。
        boolean hierarchical = hits.stream().anyMatch(h -> h.metadata() != null
                && (h.metadata().containsKey("headingPath")
                    || h.metadata().containsKey("chunkLevel")
                    || h.metadata().containsKey("parentChunkId")));
        if (hierarchical) {
            log.debug("smallToBig: hierarchical hits, skip legacy adjacent prepend (rely on mergeByParent)");
            return hits;
        }

        List<KnowledgePassage> expanded = new ArrayList<>();
        int expandedCount = 0;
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
            expandedCount++;
        }
        if (mergedOut != null && mergedOut.length > 0) mergedOut[0] = expandedCount;
        log.debug("smallToBig: expanded {} hits (adj={})", expanded.size(), adj);
        return expanded;
    }

    /** 兼容旧签名（不上报父块数），供既有单测使用。 */
    List<KnowledgePassage> mergeByParent(List<KnowledgePassage> hits, String scope, String collection) {
        return mergeByParent(hits, scope, collection, new int[1]);
    }

    List<KnowledgePassage> mergeByParent(List<KnowledgePassage> hits, String scope, String collection, int[] mergedOut) {
        boolean hasParent = false;
        for (var h : hits) {
            if (h.metadata() != null && h.metadata().containsKey("parentChunkId")) {
                hasParent = true;
                break;
            }
        }
        if (!hasParent) return null;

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

            VectorRecord parent = resolveParentChunk(parentId, siblings.get(0).docId(), scope, collection);
            if (parent == null) {
                result.addAll(siblings);
                continue;
            }

            // A3/A4: statement-aware Evidence Child 是独立原子检索单元, 绝不 small-to-big 合并回 Parent 大块。
            // Parent(chunkRole=parent)仅作上下文, 不得吞并其命中的 statement children。
            if (parent.metadata() != null && "parent".equals(parent.metadata().get("chunkRole"))) {
                result.addAll(siblings);
                continue;
            }

            String childrenJson = parent.childrenChunkIds();
            List<String> allChildren = parseJsonStringArray(childrenJson);
            if (allChildren.isEmpty()) {
                result.addAll(siblings);
                continue;
            }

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

        result.removeIf(p -> {
            if (p.metadata() == null) return false;
            String role = p.metadata().get("blockRole");
            return "header".equals(role) || "footer".equals(role);
        });

        if (mergedOut != null && mergedOut.length > 0) mergedOut[0] = mergedParents;
        log.info("mergeByParent: {} hits -> {} hits (merged {} parents, replaced {} children)", hits.size(), result.size(), mergedParents, replacedChildren);
        return result;
    }

    private VectorRecord resolveParentChunk(String parentId, String docId, String scope, String collection) {
        VectorRecord parent = vectorStore.getChunkById(parentId, scope, collection);
        if (parent != null) return parent;
        if (parentId == null || !parentId.startsWith("chunk_")) return null;
        try {
            int seq = Integer.parseInt(parentId.substring(6));
            return vectorStore.getChunkById(docId + "#" + seq, scope, collection);
        } catch (NumberFormatException e) {
            return null;
        }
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

    // ==================== RetrievalTrace 构建（S3-D 能力真实性契约） ====================

    private RetrievalTrace buildTrace(String query, RetrieveMode mode, int topK,
                                      List<ScoredRecord> dense, long denseLatMs,
                                      List<ScoredRecord> lexical, long lexicalLatMs,
                                      List<ScoredRecord> rrfList, Map<String, double[]> contrib, boolean rrfExecuted,
                                      List<ScoredRecord> reranked, String rerankStatus, int rerankInput, int rerankOutput, long rerankLatMs,
                                      List<KnowledgePassage> preS2b, List<KnowledgePassage> finalResults,
                                      String s2bStatus, int expandedParents, long totalLatMs) {
        var denseRank = rankMap(dense);
        var lexicalRank = rankMap(lexical);
        var rrfRank = rankMap(rrfList);
        var rerankRankMap = rankMap(reranked);
        Set<String> preS2bIds = new HashSet<>();
        for (var p : preS2b) preS2bIds.add(p.id());

        var rrfInst = properties.getSearch().getRrf();
        boolean rerankExecuted = RetrievalTrace.RerankStat.ACTIVE.equals(rerankStatus);

        List<RetrievalTrace.TracedCandidate> traced = new ArrayList<>();
        for (int fr = 0; fr < finalResults.size(); fr++) {
            var p = finalResults.get(fr);
            String id = p.id();
            Map<String, String> md = p.metadata() != null ? p.metadata() : Map.of();

            int[] dR = denseRank.get(id);
            int[] lR = lexicalRank.get(id);
            int[] rR = rrfRank.get(id);
            int[] rerR = rerankRankMap.get(id);
            double[] c = contrib.get(id);

            List<String> reasons = new ArrayList<>();
            boolean inDense = dR != null, inLexical = lR != null;
            if (inDense) reasons.add("DENSE_MATCH");
            if (inLexical) reasons.add("LEXICAL_MATCH");
            if (inDense && inLexical) reasons.add("HYBRID_MATCH");
            if (rerankExecuted && rerR != null && rR != null) {
                if (rerR[0] < rR[0]) reasons.add("RERANK_PROMOTED");
                else if (rerR[0] > rR[0]) reasons.add("RERANK_DEMOTED");
            }
            if (RetrievalTrace.SmallToBigStat.ACTIVE.equals(s2bStatus) && !preS2bIds.contains(id)) {
                reasons.add("PARENT_EXPANDED");
            }

            traced.add(new RetrievalTrace.TracedCandidate(
                    id, p.docId(),
                    intMeta(md, "pageNo", "page_no"),
                    listMeta(md, "regionIds", "region_ids"),
                    strMeta(md, "headingPath", "heading_path"),
                    strMeta(md, "parentChunkId", "parent_id"),
                    dR != null ? dR[0] : -1, dR != null ? scoreOf(dense, dR[1]) : 0.0,
                    lR != null ? lR[0] : -1, lR != null ? scoreOf(lexical, lR[1]) : 0.0,
                    rR != null ? rR[0] : -1, rR != null ? scoreOf(rrfList, rR[1]) : 0.0,
                    c != null && c.length > 0 ? c[0] : 0.0,
                    c != null && c.length > 1 ? c[1] : 0.0,
                    rerR != null ? rerR[0] : -1, rerR != null ? scoreOf(reranked, rerR[1]) : 0.0,
                    fr + 1,
                    reasons));
        }

        return new RetrievalTrace(
                query, "runtime", String.valueOf(mode),
                new RetrievalTrace.StageStat(dense != null && !dense.isEmpty(), size(dense), denseLatMs),
                new RetrievalTrace.StageStat(lexical != null && !lexical.isEmpty(), size(lexical), lexicalLatMs),
                new RetrievalTrace.RrfStat(rrfExecuted, rrfInst.getK(), rrfInst.getDenseWeight(), rrfInst.getLexicalWeight()),
                new RetrievalTrace.RerankStat(rerankStatus, rerankInput, rerankOutput, rerankLatMs),
                new RetrievalTrace.SmallToBigStat(s2bStatus, expandedParents),
                topK, totalLatMs, traced);
    }

    /** id -> [rank(1-based), index]。 */
    private static Map<String, int[]> rankMap(List<ScoredRecord> list) {
        Map<String, int[]> m = new HashMap<>();
        if (list == null) return m;
        for (int i = 0; i < list.size(); i++) {
            m.putIfAbsent(list.get(i).id(), new int[]{i + 1, i});
        }
        return m;
    }

    private static double scoreOf(List<ScoredRecord> list, int idx) {
        return (list != null && idx >= 0 && idx < list.size()) ? list.get(idx).score() : 0.0;
    }

    private static int size(List<?> l) { return l == null ? 0 : l.size(); }
    /** statement-aware Parent 上下文块: 排除出 primary 候选结果(A4 策略)。 */
    private static boolean isEvidenceParent(Map<String, String> md) {
        return md != null && "parent".equals(md.get("chunkRole"));
    }

    private static String strMeta(Map<String, String> md, String... keys) {
        for (String k : keys) { String v = md.get(k); if (v != null && !v.isEmpty()) return v; }
        return null;
    }

    private static int intMeta(Map<String, String> md, String... keys) {
        String v = strMeta(md, keys);
        if (v == null) return 0;
        try { return Integer.parseInt(v.trim()); } catch (NumberFormatException e) { return 0; }
    }

    private static List<String> listMeta(Map<String, String> md, String... keys) {
        String v = strMeta(md, keys);
        if (v == null) return List.of();
        String inner = v.trim();
        if (inner.startsWith("[") && inner.endsWith("]")) inner = inner.substring(1, inner.length() - 1);
        List<String> out = new ArrayList<>();
        for (String s : inner.split(",")) {
            s = s.trim().replaceAll("^\"|\"$", "");
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    /** 内部阶段收集器 —— 用于调试模式。 */
    static class StageCollector {
        final List<DebugRetrieveResult.StageSnapshot> stages = new ArrayList<>();
        void add(String name, Object data) {
            stages.add(new DebugRetrieveResult.StageSnapshot(name, data));
        }
    }

    static List<DebugCandidate> toDebugCandidates(List<ScoredRecord> records) {        if (records == null) return List.of();
        List<DebugCandidate> result = new ArrayList<>(records.size());
        for (int i = 0; i < records.size(); i++) {
            ScoredRecord r = records.get(i);
            result.add(new DebugCandidate(i + 1, r.id(), r.docId(), r.content(), r.score()));
        }
        return result;
    }
}