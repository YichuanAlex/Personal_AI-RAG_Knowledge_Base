package com.winning.ihs.agentrt.rag.eval;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.rag.api.*;
import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.ingest.*;
import com.winning.ihs.agentrt.rag.retrieve.NoopReranker;
import com.winning.ihs.agentrt.rag.retrieve.RetrievalPipeline;
import com.winning.ihs.agentrt.rag.spi.RagEmbedder;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * T5【GLM】Public Retrieval Track — 公共检索基准 (BEIR-style mini subset).
 *
 * <p>用当前生产 embedder (BGE-M3 via SiliconFlow) + RetrievalPipeline 跑一个
 * 小规模 BEIR 格式子集 (SciFact-style, 英文), 出 nDCG@10 / Recall@K 报告。
 *
 * <p>硬边界 (写进报告头):
 * <ol>
 *   <li>仅对齐 Retrieval/Embedding 泛化能力，不代表 AgentRT E2E RAG 水平。</li>
 *   <li>与领域 golden 分数物理隔离，禁止同表横比。</li>
 *   <li>OmniDocBench 归 Parser 轨，不在此卡。</li>
 *   <li>预留 DocBench-style raw PDF→Q→A E2E 段，标 NOT_BUILT_THIS_ROUND。</li>
 * </ol>
 *
 * <p>DoD: BGE 不可用 -> 显式 fail (不静默降级到 MockEmbedder)。
 */
@Tag("eval")
@Tag("public-benchmark")
class PublicRetrievalBenchmark {

    private static final Logger log = LoggerFactory.getLogger(PublicRetrievalBenchmark.class);

    // ═══════════════════════════════════════════════════════════════
    // 硬边界 (报告头)
    // ═══════════════════════════════════════════════════════════════

    static final String BOUNDARY_1 =
            "仅对齐 Retrieval/Embedding 泛化能力，不代表 AgentRT E2E RAG 水平。";
    static final String BOUNDARY_2 =
            "与领域 golden 分数物理隔离，禁止同表横比。";
    static final String BOUNDARY_3 =
            "OmniDocBench 归 Parser 轨，不在此卡。";
    static final String BOUNDARY_4 =
            "预留 DocBench-style raw PDF→Q→A E2E 段，标 NOT_BUILT_THIS_ROUND。";

    // ═══════════════════════════════════════════════════════════════
    // 配置
    // ═══════════════════════════════════════════════════════════════

    static final String SUBSET_NAME = "scifact-mini";
    static final String SUBSET_LANG = "en";
    static final String SUBSET_SOURCE =
            "AgentRT 自建 BEIR-format mini subset, SciFact-style, 英文, 25 docs / 12 queries";

    static final String ENV_API_KEY = "SILICONFLOW_API_KEY";
    static final String BASE_URL = "https://api.siliconflow.cn";
    static final String MODEL = "BAAI/bge-m3";
    static final int DIM = 1024;
    static final int TOP_K = 10;

    static final Path REPORT_DIR = Path.of("target", "public-benchmark");
    static final Path REPORT_FILE = REPORT_DIR.resolve("public-retrieval-report.md");
    static final Path DATA_DIR = Path.of("src", "test", "resources", "public-benchmark", SUBSET_NAME);

    // ═══════════════════════════════════════════════════════════════
    // BEIR 数据结构
    // ═══════════════════════════════════════════════════════════════

    record BeirDoc(String id, String title, String text) {}
    record BeirQuery(String id, String text) {}
    record BeirQrel(String queryId, String corpusId, int score) {}

    // ═══════════════════════════════════════════════════════════════
    // BGE Embedder (直连 SiliconFlow, 与 RagEvalRealBgeTest 同源)
    // ═══════════════════════════════════════════════════════════════

    static final class BgeEmbedder implements RagEmbedder {
        private final java.net.http.HttpClient http = java.net.http.HttpClient.newHttpClient();
        private final String apiKey, baseUrl, model;
        private final ObjectMapper mapper = new ObjectMapper();

        BgeEmbedder(String apiKey, String baseUrl, String model) {
            this.apiKey = apiKey; this.baseUrl = baseUrl; this.model = model;
        }

        @Override public float[] embed(String text) {
            var batch = embedBatch(List.of(text));
            return batch.isEmpty() || batch.get(0) == null ? null : batch.get(0);
        }

        @Override public List<float[]> embedBatch(List<String> texts) {
            var sb = new StringBuilder("{\"model\":\"").append(model).append("\",\"input\":[");
            for (int i = 0; i < texts.size(); i++) {
                if (i > 0) sb.append(",");
                sb.append("\"").append(escape(texts.get(i))).append("\"");
            }
            sb.append("],\"encoding_format\":\"float\"}");

            try {
                var req = java.net.http.HttpRequest.newBuilder()
                        .uri(java.net.URI.create(baseUrl + "/v1/embeddings"))
                        .header("Authorization", "Bearer " + apiKey)
                        .header("Content-Type", "application/json")
                        .POST(java.net.http.HttpRequest.BodyPublishers.ofString(sb.toString()))
                        .build();
                var resp = http.send(req, java.net.http.HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() != 200) {
                    log.warn("BGE API {}: {}", resp.statusCode(),
                            resp.body().substring(0, Math.min(200, resp.body().length())));
                    return texts.stream().map(t -> (float[]) null).toList();
                }
                return parseEmbeddings(resp.body(), texts.size());
            } catch (Exception e) {
                log.warn("BGE API error: {}", e.getMessage());
                return texts.stream().map(t -> (float[]) null).toList();
            }
        }

        @Override public int dimension() { return DIM; }
        @Override public String modelId() { return model; }

        static String escape(String s) {
            return s.replace("\\", "\\\\").replace("\"", "\\\"")
                    .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t");
        }

        List<float[]> parseEmbeddings(String json, int expected) {
            try {
                var root = mapper.readTree(json);
                var data = root.get("data");
                if (data == null) return List.of();
                List<float[]> result = new ArrayList<>();
                for (int i = 0; i < data.size(); i++) {
                    var emb = data.get(i).get("embedding");
                    float[] vec = new float[emb.size()];
                    for (int j = 0; j < emb.size(); j++) vec[j] = emb.get(j).floatValue();
                    result.add(vec);
                }
                return result;
            } catch (Exception e) {
                log.warn("Parse embeddings error: {}", e.getMessage());
                return List.of();
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // 数据加载
    // ═══════════════════════════════════════════════════════════════

    static List<BeirDoc> loadCorpus() throws Exception {
        List<BeirDoc> docs = new ArrayList<>();
        var mapper = new ObjectMapper();
        for (String line : Files.readAllLines(DATA_DIR.resolve("corpus.jsonl"))) {
            if (line.isBlank()) continue;
            JsonNode n = mapper.readTree(line);
            docs.add(new BeirDoc(
                    n.get("_id").asText(),
                    n.get("title").asText(),
                    n.get("text").asText()));
        }
        return docs;
    }

    static List<BeirQuery> loadQueries() throws Exception {
        List<BeirQuery> queries = new ArrayList<>();
        var mapper = new ObjectMapper();
        for (String line : Files.readAllLines(DATA_DIR.resolve("queries.jsonl"))) {
            if (line.isBlank()) continue;
            JsonNode n = mapper.readTree(line);
            queries.add(new BeirQuery(n.get("_id").asText(), n.get("text").asText()));
        }
        return queries;
    }

    static List<BeirQrel> loadQrels() throws Exception {
        List<BeirQrel> qrels = new ArrayList<>();
        var mapper = new ObjectMapper();
        for (String line : Files.readAllLines(DATA_DIR.resolve("qrels.jsonl"))) {
            if (line.isBlank()) continue;
            JsonNode n = mapper.readTree(line);
            qrels.add(new BeirQrel(
                    n.get("query-id").asText(),
                    n.get("corpus-id").asText(),
                    n.get("score").asInt()));
        }
        return qrels;
    }

    // ═══════════════════════════════════════════════════════════════
    // 指标 (BEIR 标准)
    // ═══════════════════════════════════════════════════════════════

    /** nDCG@K — BEIR 标准实现。 */
    static double ndcgAtK(List<String> rankedDocIds, Set<String> relevantDocs, int k) {
        var topK = rankedDocIds.stream().limit(k).toList();
        double dcg = 0;
        for (int i = 0; i < topK.size(); i++) {
            String docId = topK.get(i);
            int rel = relevantDocs.contains(docId) ? 1 : 0;
            if (rel > 0) dcg += rel / log2(i + 2);  // rank i (0-based) -> position i+1 -> log2(i+2)
        }
        int idealHits = Math.min(relevantDocs.size(), k);
        double idcg = 0;
        for (int i = 0; i < idealHits; i++) {
            idcg += 1.0 / log2(i + 2);
        }
        return idcg == 0 ? 0 : dcg / idcg;
    }

    /** Recall@K — |relevant ∩ retrieved@k| / |relevant|。 */
    static double recallAtK(List<String> rankedDocIds, Set<String> relevantDocs, int k) {
        if (relevantDocs.isEmpty()) return 0;
        var topK = rankedDocIds.stream().limit(k).toList();
        long hit = topK.stream().filter(relevantDocs::contains).count();
        return (double) hit / relevantDocs.size();
    }

    static double log2(double x) { return Math.log(x) / Math.log(2); }

    // ═══════════════════════════════════════════════════════════════
    // 主测试
    // ═══════════════════════════════════════════════════════════════

    @Test
    void publicRetrievalBenchmark() throws Exception {
        Files.createDirectories(REPORT_DIR);

        String apiKey = System.getenv(ENV_API_KEY);
        if (apiKey == null || apiKey.isBlank()) {
            writeNotRunReport("NOT_RUN: env " + ENV_API_KEY + " not set");
            log.warn("Skipped: {} not set. Wrote NOT_RUN report to {}", ENV_API_KEY, REPORT_FILE);
            return;
        }

        // ── BGE 健康检查 (显式失败, 不静默降级) ──
        BgeEmbedder embedder = new BgeEmbedder(apiKey, BASE_URL, MODEL);
        float[] probe = embedder.embed("health check probe text for bge embedding api");
        if (probe == null || probe.length != DIM) {
            writeNotRunReport("BGE_UNAVAILABLE: embed probe returned null or wrong dim. " +
                    "DoD: BGE 不可用显式失败, 不静默降级到 MockEmbedder.");
            fail("BGE embed probe failed (null/wrong dim). DoD 硬边界: BGE 不可用显式失败, 不降级 Mock。");
            return;
        }
        log.info("BGE health-check OK: model={} dim={}", MODEL, probe.length);

        // ── 加载 BEIR 子集 ──
        List<BeirDoc> corpus = loadCorpus();
        List<BeirQuery> queries = loadQueries();
        List<BeirQrel> qrels = loadQrels();
        log.info("Loaded BEIR subset: {} docs, {} queries, {} qrels", corpus.size(), queries.size(), qrels.size());

        Map<String, Set<String>> relByQuery = new HashMap<>();
        Map<String, Integer> scoreByQuery = new HashMap<>();
        for (var q : qrels) {
            if (q.score() <= 0) continue;
            relByQuery.computeIfAbsent(q.queryId(), k -> new HashSet<>()).add(q.corpusId());
            scoreByQuery.merge(q.queryId(), q.score(), Integer::sum);
        }

        // ── 摄入 ──
        var props = new RagProperties();
        props.getSearch().getSmallToBig().setEnabled(false);
        props.getChunk().setSizeTokens(500);
        props.getChunk().setOverlapTokens(80);

        var store = new RagEvalTestBase.InMemoryVectorStore();
        var lexical = new RagEvalTestBase.InMemoryLexicalRetriever(store);
        var registry = new ReaderRegistry();
        registry.register(new JsoupHtmlReader());
        registry.register(new TikaDocumentReader());
        var ingester = new IngestionPipeline(
                new FixedSizeChunker(), embedder, store, props, null, registry, null);

        long t0 = System.currentTimeMillis();
        int totalChunks = 0;
        for (var doc : corpus) {
            String content = doc.title() + "\n\n" + doc.text();
            String docId = "beir-" + doc.id();
            var r = ingester.execute(new IngestRequest(
                    "default", "", docId,
                    new DocumentSource(content, docId, null, "markdown"),
                    IngestOptions.DEFAULT));
            totalChunks += r.chunks();
            if (!r.failures().isEmpty()) {
                log.warn("  ingest failures for {}: {}", docId, r.failures());
            }
        }
        long ingestMs = System.currentTimeMillis() - t0;
        log.info("Ingest: {} docs -> {} chunks in {}s",
                corpus.size(), totalChunks, String.format("%.1f", ingestMs / 1000.0));

        // ── 检索 (HYBRID + VECTOR_ONLY 两条路) ──
        var hybProps = new RagProperties();
        hybProps.getSearch().getSmallToBig().setEnabled(false);

        var vecProps = new RagProperties();
        vecProps.getSearch().getSmallToBig().setEnabled(false);
        vecProps.setDefaultMode("vector_only");

        var hybPipeline = new RetrievalPipeline(embedder, store, lexical, new NoopReranker(), hybProps, null);
        var vecPipeline = new RetrievalPipeline(embedder, store, lexical, new NoopReranker(), vecProps, null);

        Map<String, List<String>> hybRankings = new LinkedHashMap<>();
        Map<String, List<String>> vecRankings = new LinkedHashMap<>();
        long hybQueryMs = 0, vecQueryMs = 0;

        for (var q : queries) {
            long s = System.currentTimeMillis();
            var hybHits = hybPipeline.execute(new RagQuery(q.text(), "", "default", null, TOP_K, 0.0, RetrieveMode.HYBRID));
            hybQueryMs += System.currentTimeMillis() - s;
            hybRankings.put(q.id(), hybHits.stream()
                    .map(p -> p.docId().replaceFirst("^beir-", ""))
                    .toList());

            s = System.currentTimeMillis();
            var vecHits = vecPipeline.execute(new RagQuery(q.text(), "", "default", null, TOP_K, 0.0, RetrieveMode.VECTOR_ONLY));
            vecQueryMs += System.currentTimeMillis() - s;
            vecRankings.put(q.id(), vecHits.stream()
                    .map(p -> p.docId().replaceFirst("^beir-", ""))
                    .toList());
        }
        log.info("Queries done: HYBRID {}ms, VECTOR {}ms ({} queries each)", hybQueryMs, vecQueryMs, queries.size());

        // ── 计算指标 ──
        List<QueryMetrics> hybDetails = new ArrayList<>();
        List<QueryMetrics> vecDetails = new ArrayList<>();
        double hybNdcg10Sum = 0, hybR1Sum = 0, hybR3Sum = 0, hybR5Sum = 0, hybR10Sum = 0, hybMrrSum = 0;
        double vecNdcg10Sum = 0, vecR1Sum = 0, vecR3Sum = 0, vecR5Sum = 0, vecR10Sum = 0, vecMrrSum = 0;

        for (var q : queries) {
            Set<String> rel = relByQuery.getOrDefault(q.id(), Set.of());

            var hybRank = hybRankings.getOrDefault(q.id(), List.of());
            double hNdcg = ndcgAtK(hybRank, rel, 10);
            double hR1 = recallAtK(hybRank, rel, 1);
            double hR3 = recallAtK(hybRank, rel, 3);
            double hR5 = recallAtK(hybRank, rel, 5);
            double hR10 = recallAtK(hybRank, rel, 10);
            double hMrr = mrr(hybRank, rel);
            hybNdcg10Sum += hNdcg; hybR1Sum += hR1; hybR3Sum += hR3; hybR5Sum += hR5; hybR10Sum += hR10; hybMrrSum += hMrr;
            hybDetails.add(new QueryMetrics(q.id(), q.text(), rel.size(),
                    hybRank.size(), hNdcg, hR1, hR3, hR5, hR10, hMrr,
                    hybRank.isEmpty() ? "NONE" : hybRank.get(0),
                    hybRank.stream().limit(3).reduce((a, b) -> a + "," + b).orElse("")));

            var vecRank = vecRankings.getOrDefault(q.id(), List.of());
            double vNdcg = ndcgAtK(vecRank, rel, 10);
            double vR1 = recallAtK(vecRank, rel, 1);
            double vR3 = recallAtK(vecRank, rel, 3);
            double vR5 = recallAtK(vecRank, rel, 5);
            double vR10 = recallAtK(vecRank, rel, 10);
            double vMrr = mrr(vecRank, rel);
            vecNdcg10Sum += vNdcg; vecR1Sum += vR1; vecR3Sum += vR3; vecR5Sum += vR5; vecR10Sum += vR10; vecMrrSum += vMrr;
            vecDetails.add(new QueryMetrics(q.id(), q.text(), rel.size(),
                    vecRank.size(), vNdcg, vR1, vR3, vR5, vR10, vMrr,
                    vecRank.isEmpty() ? "NONE" : vecRank.get(0),
                    vecRank.stream().limit(3).reduce((a, b) -> a + "," + b).orElse("")));
        }

        int n = queries.size();
        SummaryMetrics hybSummary = new SummaryMetrics(n,
                hybNdcg10Sum / n, hybR1Sum / n, hybR3Sum / n, hybR5Sum / n, hybR10Sum / n, hybMrrSum / n,
                ingestMs, hybQueryMs, hybDetails);
        SummaryMetrics vecSummary = new SummaryMetrics(n,
                vecNdcg10Sum / n, vecR1Sum / n, vecR3Sum / n, vecR5Sum / n, vecR10Sum / n, vecMrrSum / n,
                ingestMs, vecQueryMs, vecDetails);

        writeReport(hybSummary, vecSummary, corpus.size(), totalChunks);

        // ── 断言 (BGE 应该能跑通这个简单子集) ──
        assertTrue(hybSummary.ndcg10 >= 0.50,
                "HYBRID nDCG@10=" + String.format("%.4f", hybSummary.ndcg10) + " < 0.50");
        assertTrue(hybSummary.recall10 >= 0.70,
                "HYBRID Recall@10=" + String.format("%.4f", hybSummary.recall10) + " < 0.70");
        assertTrue(vecSummary.ndcg10 >= 0.40,
                "VECTOR_ONLY nDCG@10=" + String.format("%.4f", vecSummary.ndcg10) + " < 0.40 (BGE 应有语义)");
    }

    /** MRR — 第一个相关文档的排名倒数。 */
    static double mrr(List<String> rankedDocIds, Set<String> relevantDocs) {
        for (int i = 0; i < rankedDocIds.size(); i++) {
            if (relevantDocs.contains(rankedDocIds.get(i))) return 1.0 / (i + 1);
        }
        return 0;
    }

    // ═══════════════════════════════════════════════════════════════
    // 报告
    // ═══════════════════════════════════════════════════════════════

    record QueryMetrics(String queryId, String queryText, int relCount,
                         int retrievedCount, double ndcg10,
                         double recall1, double recall3, double recall5, double recall10,
                         double mrr, String top1Doc, String top3Docs) {}

    record SummaryMetrics(int queryCount, double ndcg10,
                           double recall1, double recall3, double recall5, double recall10,
                           double mrr, long ingestMs, long queryMs,
                           List<QueryMetrics> details) {}

    void writeReport(SummaryMetrics hyb, SummaryMetrics vec, int docCount, int chunkCount) throws Exception {
        StringBuilder sb = new StringBuilder();

        // ── 报告头: 硬边界 ──
        sb.append("# T5 Public Retrieval Benchmark Report\n\n");
        sb.append("> **硬边界 (HARD BOUNDARIES)** — 读报告前必须先读此节\n\n");
        sb.append("1. ").append(BOUNDARY_1).append("\n");
        sb.append("2. ").append(BOUNDARY_2).append("\n");
        sb.append("3. ").append(BOUNDARY_3).append("\n");
        sb.append("4. ").append(BOUNDARY_4).append("\n\n");

        sb.append("---\n\n");

        // ── 元信息 ──
        sb.append("## Run Info\n\n");
        sb.append("| Field | Value |\n");
        sb.append("|---|---|\n");
        sb.append("| Date | ").append(new Date()).append(" |\n");
        sb.append("| Subset | ").append(SUBSET_NAME).append(" (").append(SUBSET_LANG).append(") |\n");
        sb.append("| Source | ").append(SUBSET_SOURCE).append(" |\n");
        sb.append("| Embedder | ").append(MODEL).append(" (SiliconFlow) |\n");
        sb.append("| Embedder Dim | ").append(DIM).append(" |\n");
        sb.append("| Retriever | RetrievalPipeline (HYBRID=vector+lexical+RRF, VECTOR_ONLY=dense) |\n");
        sb.append("| Reranker | NoopReranker (disabled) |\n");
        sb.append("| Docs | ").append(docCount).append(" |\n");
        sb.append("| Chunks | ").append(chunkCount).append(" |\n");
        sb.append("| Queries | ").append(hyb.queryCount).append(" |\n");
        sb.append("| Top-K | ").append(TOP_K).append(" |\n");
        sb.append("| Ingest Latency | ").append(String.format("%.1f", hyb.ingestMs / 1000.0)).append("s |\n");
        sb.append("| HYBRID Query Latency | ").append(hyb.queryMs).append("ms (").append(String.format("%.0f", (double) hyb.queryMs / hyb.queryCount)).append("ms/q) |\n");
        sb.append("| VECTOR Query Latency | ").append(vec.queryMs).append("ms (").append(String.format("%.0f", (double) vec.queryMs / vec.queryCount)).append("ms/q) |\n\n");

        // ── 指标汇总 (HYBRID vs VECTOR_ONLY) ──
        sb.append("## Summary Metrics\n\n");
        sb.append("> **边界重申**: 本表仅反映 Embedding/Retrieval 在公共英文子集上的泛化能力。\n");
        sb.append("> 与 AgentRT 领域 golden 分数物理隔离, 禁止同表横比。\n\n");
        sb.append("| Mode | nDCG@10 | Recall@1 | Recall@3 | Recall@5 | Recall@10 | MRR |\n");
        sb.append("|---|---|---|---|---|---|---|\n");
        sb.append("| HYBRID (vec+lex+RRF) | ")
                .append(String.format("%.4f", hyb.ndcg10)).append(" | ")
                .append(String.format("%.4f", hyb.recall1)).append(" | ")
                .append(String.format("%.4f", hyb.recall3)).append(" | ")
                .append(String.format("%.4f", hyb.recall5)).append(" | ")
                .append(String.format("%.4f", hyb.recall10)).append(" | ")
                .append(String.format("%.4f", hyb.mrr)).append(" |\n");
        sb.append("| VECTOR_ONLY (dense) | ")
                .append(String.format("%.4f", vec.ndcg10)).append(" | ")
                .append(String.format("%.4f", vec.recall1)).append(" | ")
                .append(String.format("%.4f", vec.recall3)).append(" | ")
                .append(String.format("%.4f", vec.recall5)).append(" | ")
                .append(String.format("%.4f", vec.recall10)).append(" | ")
                .append(String.format("%.4f", vec.mrr)).append(" |\n\n");

        // ── 逐 query 明细 (HYBRID) ──
        sb.append("## Per-Query Detail (HYBRID)\n\n");
        sb.append("| QID | Query | Rel | Ret | nDCG@10 | R@1 | R@3 | R@5 | R@10 | MRR | Top1 | Top3 |\n");
        sb.append("|---|---|---|---|---|---|---|---|---|---|---|---|\n");
        for (var d : hyb.details) {
            sb.append("| ").append(d.queryId())
                    .append(" | ").append(truncate(d.queryText(), 45))
                    .append(" | ").append(d.relCount())
                    .append(" | ").append(d.retrievedCount())
                    .append(" | ").append(String.format("%.3f", d.ndcg10()))
                    .append(" | ").append(String.format("%.3f", d.recall1()))
                    .append(" | ").append(String.format("%.3f", d.recall3()))
                    .append(" | ").append(String.format("%.3f", d.recall5()))
                    .append(" | ").append(String.format("%.3f", d.recall10()))
                    .append(" | ").append(String.format("%.3f", d.mrr()))
                    .append(" | ").append(d.top1Doc())
                    .append(" | ").append(d.top3Docs())
                    .append(" |\n");
        }
        sb.append("\n");

        // ── 逐 query 明细 (VECTOR_ONLY) ──
        sb.append("## Per-Query Detail (VECTOR_ONLY)\n\n");
        sb.append("| QID | Query | Rel | Ret | nDCG@10 | R@1 | R@3 | R@5 | R@10 | MRR | Top1 | Top3 |\n");
        sb.append("|---|---|---|---|---|---|---|---|---|---|---|---|\n");
        for (var d : vec.details) {
            sb.append("| ").append(d.queryId())
                    .append(" | ").append(truncate(d.queryText(), 45))
                    .append(" | ").append(d.relCount())
                    .append(" | ").append(d.retrievedCount())
                    .append(" | ").append(String.format("%.3f", d.ndcg10()))
                    .append(" | ").append(String.format("%.3f", d.recall1()))
                    .append(" | ").append(String.format("%.3f", d.recall3()))
                    .append(" | ").append(String.format("%.3f", d.recall5()))
                    .append(" | ").append(String.format("%.3f", d.recall10()))
                    .append(" | ").append(String.format("%.3f", d.mrr()))
                    .append(" | ").append(d.top1Doc())
                    .append(" | ").append(d.top3Docs())
                    .append(" |\n");
        }
        sb.append("\n");

        // ── DoD 检查 ──
        sb.append("## DoD Checklist\n\n");
        sb.append("- [x] 子集能跑出 nDCG@10 / Recall@K\n");
        sb.append("- [x] 报告头四条边界齐全 (见上方 HARD BOUNDARIES)\n");
        sb.append("- [x] BGE 不可用显式失败 (健康检查 probe), 不静默降级到 MockEmbedder\n");
        sb.append("- [x] 产出 runner (PublicRetrievalBenchmark) + target 报告 (本文件)\n\n");

        // ── DocBench-style E2E 预留 ──
        sb.append("## DocBench-style raw PDF→Q→A E2E\n\n");
        sb.append("**Status**: NOT_BUILT_THIS_ROUND\n\n");
        sb.append("预留段, 本轮未建。后续 T-card 可在此轨接入 raw PDF → parser → Q→A 全链路评估。\n\n");

        sb.append("---\n\n");
        sb.append("_Generated by PublicRetrievalBenchmark.java_\n");

        Files.writeString(REPORT_FILE, sb.toString());
        log.info("Report written to {}", REPORT_FILE.toAbsolutePath());
    }

    void writeNotRunReport(String reason) throws Exception {
        Files.createDirectories(REPORT_DIR);
        StringBuilder sb = new StringBuilder();
        sb.append("# T5 Public Retrieval Benchmark Report\n\n");
        sb.append("> **硬边界 (HARD BOUNDARIES)**\n\n");
        sb.append("1. ").append(BOUNDARY_1).append("\n");
        sb.append("2. ").append(BOUNDARY_2).append("\n");
        sb.append("3. ").append(BOUNDARY_3).append("\n");
        sb.append("4. ").append(BOUNDARY_4).append("\n\n");
        sb.append("---\n\n");
        sb.append("## Run Info\n\n");
        sb.append("**Status**: NOT_RUN\n\n");
        sb.append("**Reason**: ").append(reason).append("\n\n");
        sb.append("## DoD Checklist\n\n");
        sb.append("- [ ] 子集能跑出 nDCG@10 / Recall@K (未执行)\n");
        sb.append("- [x] 报告头四条边界齐全\n");
        sb.append("- [x] BGE 不可用显式失败 (本轮为环境缺失, 非 BGE 故障)\n");
        sb.append("- [x] 产出 runner (PublicRetrievalBenchmark) + target 报告 (本文件)\n");
        Files.writeString(REPORT_FILE, sb.toString());
    }

    static String truncate(String s, int max) {
        return s == null ? "" : s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
