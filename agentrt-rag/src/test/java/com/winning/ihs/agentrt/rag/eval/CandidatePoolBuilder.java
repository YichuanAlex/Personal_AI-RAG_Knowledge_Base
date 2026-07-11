package com.winning.ihs.agentrt.rag.eval;

import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.spi.ScoredRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.util.*;

import static com.winning.ihs.agentrt.rag.eval.RetrievalReplay.ReplayContext;

/**
 * Candidate pooling harness。
 *
 * <p>输入 queryId + query，基于 {@link ReplayContext}（真 PG BM25 + 真 BGE Dense）产出
 * 四路候选：BM25 top-K、Dense top-K、RRF top-K、Rerank top-K，取去重 union。
 * 每候选记录其出现的 lane 及在该 lane 的原始 rank / score。
 *
 * <p>硬约束：真调 PG + BGE，禁 mock。BGE embedding / rerank 不可用时显式抛异常，
 * 不静默降级（不复用 {@code BgeReranker} 的截断兜底）。
 */
public class CandidatePoolBuilder {

    private static final Logger log = LoggerFactory.getLogger(CandidatePoolBuilder.class);

    public static final String LANE_BM25 = "bm25";
    public static final String LANE_DENSE = "dense";
    public static final String LANE_RRF = "rrf";
    public static final String LANE_RERANK = "rerank";

    /** 单候选在某 lane 的来源坐标（rank 从 1 起）。 */
    public record LaneHit(String lane, int rank, double score) {}

    /** union 后的单个候选，含来源 lane 列表。 */
    public record PoolCandidate(String chunkId, String docId, String content, List<LaneHit> lanes) {}

    /** 单 query 的候选池产物。 */
    public record QueryPool(
            String queryId,
            String query,
            int laneTopK,
            int poolSize,
            Map<String, Integer> laneCounts,
            List<PoolCandidate> candidates
    ) {}

    private final ReplayContext ctx;
    private final int laneTopK;
    private final RestTemplate rerankClient;

    public CandidatePoolBuilder(ReplayContext ctx, int laneTopK) {
        if (ctx == null) throw new IllegalArgumentException("ReplayContext must not be null");
        if (laneTopK <= 0) throw new IllegalArgumentException("laneTopK must be > 0");
        this.ctx = ctx;
        this.laneTopK = laneTopK;
        var factory = new org.springframework.http.client.SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(30));
        this.rerankClient = new RestTemplate(factory);
    }

    public QueryPool build(String queryId, String query) {
        if (queryId == null || queryId.isBlank()) throw new IllegalArgumentException("queryId blank");
        if (query == null || query.isBlank()) throw new IllegalArgumentException("query blank for " + queryId);

        String scope = ctx.scope();
        String col = ctx.collection();

        // Lane 1: BM25（真 PG 全文）
        List<ScoredRecord> bm25 = ctx.lexical().search(query, List.of(), laneTopK, null, scope, col);

        // Lane 2: Dense（真 BGE embed -> 真 PG 向量检索）；embed 不可用直接抛
        float[] vec = ctx.embedder().embed(query);
        if (vec == null || vec.length == 0) {
            throw new IllegalStateException("BGE embedding returned empty vector for " + queryId);
        }
        List<ScoredRecord> dense = ctx.vectorStore().search(vec, laneTopK, null, scope, col);

        // Lane 3: RRF（对 bm25 ∪ dense 全量融合，取 topK）
        List<ScoredRecord> rrfFull = rrfFuse(dense, bm25);
        List<ScoredRecord> rrf = head(rrfFull, laneTopK);

        // Lane 4: Rerank（对 RRF 全量候选做真 BGE 精排，取 topK）；不可用直接抛
        List<ScoredRecord> reranked = rerankStrict(query, rrfFull, laneTopK, queryId);
        List<ScoredRecord> rerank = head(reranked, laneTopK);

        List<ScoredRecord> bm25Top = head(bm25, laneTopK);
        List<ScoredRecord> denseTop = head(dense, laneTopK);

        // union 去重（按 chunkId），聚合 lane 命中
        LinkedHashMap<String, Agg> union = new LinkedHashMap<>();
        collect(union, LANE_BM25, bm25Top);
        collect(union, LANE_DENSE, denseTop);
        collect(union, LANE_RRF, rrf);
        collect(union, LANE_RERANK, rerank);

        List<PoolCandidate> candidates = new ArrayList<>(union.size());
        for (var a : union.values()) {
            candidates.add(new PoolCandidate(a.chunkId, a.docId, a.content, List.copyOf(a.lanes)));
        }
        candidates.sort(Comparator
                .comparingInt((PoolCandidate p) -> minRank(p))
                .thenComparing(PoolCandidate::chunkId));

        Map<String, Integer> laneCounts = new LinkedHashMap<>();
        laneCounts.put(LANE_BM25, bm25Top.size());
        laneCounts.put(LANE_DENSE, denseTop.size());
        laneCounts.put(LANE_RRF, rrf.size());
        laneCounts.put(LANE_RERANK, rerank.size());

        log.info("pool[{}] union={} (bm25={} dense={} rrf={} rerank={})",
                queryId, candidates.size(), bm25Top.size(), denseTop.size(), rrf.size(), rerank.size());

        return new QueryPool(queryId, query, laneTopK, candidates.size(), laneCounts, candidates);
    }

    private static int minRank(PoolCandidate p) {
        int min = Integer.MAX_VALUE;
        for (var h : p.lanes()) min = Math.min(min, h.rank());
        return min;
    }

    private static final class Agg {
        final String chunkId;
        final String docId;
        final String content;
        final List<LaneHit> lanes = new ArrayList<>();
        Agg(String chunkId, String docId, String content) {
            this.chunkId = chunkId; this.docId = docId; this.content = content;
        }
    }

    private static void collect(Map<String, Agg> union, String lane, List<ScoredRecord> list) {
        for (int i = 0; i < list.size(); i++) {
            var r = list.get(i);
            var agg = union.computeIfAbsent(r.id(), k -> new Agg(r.id(), r.docId(), r.content()));
            agg.lanes.add(new LaneHit(lane, i + 1, r.score()));
        }
    }

    private static <T> List<T> head(List<T> list, int n) {
        if (list.size() <= n) return list;
        return new ArrayList<>(list.subList(0, n));
    }

    /** 加权 RRF：score(id) = Σ_lane w/(k + rank)，与生产 RetrievalPipeline.rrfFuse 同式。 */
    private List<ScoredRecord> rrfFuse(List<ScoredRecord> dense, List<ScoredRecord> bm25) {
        RagProperties.Rrf cfg = ctx.props().getSearch().getRrf();
        double k = cfg.getK();
        double[] weights = {cfg.getDenseWeight(), cfg.getLexicalWeight()};
        List<List<ScoredRecord>> lanes = List.of(dense, bm25);

        Map<String, Double> scores = new LinkedHashMap<>();
        Map<String, ScoredRecord> combined = new LinkedHashMap<>();
        for (int li = 0; li < lanes.size(); li++) {
            var lane = lanes.get(li);
            double w = weights[li];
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
                })
                .toList();
    }

    /**
     * 严格 BGE rerank —— 直连 SiliconFlow /v1/rerank。
     * 任何异常 / 非 2xx / 响应缺 results 一律抛 {@link IllegalStateException}，绝不静默降级。
     */
    private List<ScoredRecord> rerankStrict(String query, List<ScoredRecord> candidates, int topN, String queryId) {
        if (candidates.isEmpty()) {
            throw new IllegalStateException("no RRF candidates to rerank for " + queryId);
        }
        RagProperties.Rerank rc = ctx.props().getRerank();
        String apiKey = rc.getApiKey();
        if (apiKey == null || apiKey.isBlank()) {
            apiKey = ctx.props().getEmbedding().getApiKey();
        }
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("BGE rerank API key not configured (query " + queryId + ")");
        }
        String base = rc.getBaseUrl();
        if (base == null || base.isBlank()) base = ctx.props().getEmbedding().getBaseUrl();
        base = base.replaceAll("/v1$", "");
        String model = rc.getProvider();
        if (model == null || model.isBlank() || model.equals("bge-reranker")) {
            model = "BAAI/bge-reranker-v2-m3";
        }

        List<String> documents = candidates.stream()
                .map(ScoredRecord::content)
                .map(c -> c != null && c.length() > 1500 ? c.substring(0, 1500) : (c == null ? "" : c))
                .toList();

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("Authorization", "Bearer " + apiKey);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("query", query);
        body.put("documents", documents);
        body.put("top_n", topN > 0 ? topN : candidates.size());
        body.put("return_documents", false);

        ResponseEntity<Map> resp;
        try {
            resp = rerankClient.exchange(base + "/v1/rerank", HttpMethod.POST,
                    new HttpEntity<>(body, headers), Map.class);
        } catch (Exception e) {
            throw new IllegalStateException("BGE rerank call failed for " + queryId
                    + " (" + e.getClass().getSimpleName() + "): " + e.getMessage(), e);
        }
        if (resp.getStatusCode().value() / 100 != 2 || resp.getBody() == null) {
            throw new IllegalStateException("BGE rerank non-2xx for " + queryId + ": " + resp.getStatusCode());
        }
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> results = (List<Map<String, Object>>) resp.getBody().get("results");
        if (results == null || results.isEmpty()) {
            throw new IllegalStateException("BGE rerank returned no results for " + queryId);
        }

        List<ScoredRecord> out = new ArrayList<>(results.size());
        for (var r : results) {
            int idx = ((Number) r.get("index")).intValue();
            double score = ((Number) r.get("relevance_score")).doubleValue();
            var orig = candidates.get(idx);
            out.add(new ScoredRecord(orig.id(), orig.docId(), orig.content(), score, orig.metadata(), orig.sourceUri()));
        }
        return out;
    }
}
