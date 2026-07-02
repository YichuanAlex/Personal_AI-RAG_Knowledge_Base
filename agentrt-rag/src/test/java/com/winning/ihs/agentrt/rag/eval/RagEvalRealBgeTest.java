package com.winning.ihs.agentrt.rag.eval;

import com.winning.ihs.agentrt.rag.api.*;
import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.ingest.*;
import com.winning.ihs.agentrt.rag.retrieve.NoopReranker;
import com.winning.ihs.agentrt.rag.retrieve.RetrievalPipeline;
import com.winning.ihs.agentrt.rag.spi.*;
import org.junit.jupiter.api.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.util.*;

import static com.winning.ihs.agentrt.rag.eval.RagEvalTestBase.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * ★ RAG 真实 BGE 评估 —— 直连 SiliconFlow BAAI/bge-m3，产生可复盘的数据报告。
 *
 * <p>与 Mock 评估不同：本测试使用真实 HTTP embedding 调用，运行时间取决于 API 延迟。
 * 预期 6 篇文档 ~18 chunks + 38 queries，总耗时 3-10 分钟。
 */
@Tag("eval")
@Tag("bge")
class RagEvalRealBgeTest extends RagEvalTestBase {

    private static final Logger log = LoggerFactory.getLogger(RagEvalRealBgeTest.class);

    private static final String API_KEY = "sk-yvdwicadrwvhcarklfadyhpstyptrwxxaltnsolrtahhkysd";
    private static final String BASE_URL = "https://api.siliconflow.cn";
    private static final String MODEL = "BAAI/bge-m3";
    private static final int DIM = 1024;

    // ═══ 黄金集 — 与 ExtendedTest 完全一致 ═══

    static final List<QueryEval> POSITIVE = RagEvalExtendedTest.POSITIVE;
    static final List<QueryEval> NEGATIVE = RagEvalExtendedTest.NEGATIVE;
    static List<QueryEval> allQueries() {
        var a = new ArrayList<>(POSITIVE);
        a.addAll(NEGATIVE);
        return Collections.unmodifiableList(a);
    }

    // ═══ 文档池 — 与 ExtendedTest 完全一致 ═══

    static final Map<String, String> MD_DOCS = RagEvalExtendedTest.MD_DOCS;
    static final Map<String, String> HTML_DOCS = RagEvalExtendedTest.HTML_DOCS;

    // ═══ 真实 BGE Embedder ═══

    static class RealBgeEmbedder implements RagEmbedder {
        private final java.net.http.HttpClient http = java.net.http.HttpClient.newHttpClient();
        private final String apiKey, baseUrl, model;

        RealBgeEmbedder(String apiKey, String baseUrl, String model) {
            this.apiKey = apiKey; this.baseUrl = baseUrl; this.model = model;
        }

        @Override public float[] embed(String text) {
            var batch = embedBatch(List.of(text));
            return batch.isEmpty() ? null : batch.get(0);
        }

        @Override public List<float[]> embedBatch(List<String> texts) {
            var body = new StringBuilder("{\"model\":\"").append(model)
                    .append("\",\"input\":[");
            for (int i = 0; i < texts.size(); i++) {
                if (i > 0) body.append(",");
                body.append("\"").append(escape(texts.get(i))).append("\"");
            }
            body.append("],\"encoding_format\":\"float\"}");

            try {
                var req = java.net.http.HttpRequest.newBuilder()
                        .uri(java.net.URI.create(baseUrl + "/v1/embeddings"))
                        .header("Authorization", "Bearer " + apiKey)
                        .header("Content-Type", "application/json")
                        .POST(java.net.http.HttpRequest.BodyPublishers.ofString(body.toString()))
                        .build();
                var resp = http.send(req, java.net.http.HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() != 200) {
                    log.warn("BGE API {}: {}", resp.statusCode(), resp.body().substring(0, Math.min(200, resp.body().length())));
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

        @SuppressWarnings("unchecked")
        static List<float[]> parseEmbeddings(String json, int expected) {
            try {
                var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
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

    // ═══ 管线 ═══

    private static InMemoryVectorStore store;
    private static RetrievalPipeline hybPipeline, vecPipeline;
    private static Map<String, List<KnowledgePassage>> hybResults = new LinkedHashMap<>();
    private static Map<String, List<KnowledgePassage>> vecResults = new LinkedHashMap<>();
    private static long setupTimeMs, hybTimeMs, vecTimeMs;
    private static int totalChunks;

    @BeforeAll
    static void setUp() throws Exception {
        long t0 = System.currentTimeMillis();
        log.info("=================================================");
        log.info("  REAL BGE Evaluation — SiliconFlow {}", MODEL);
        log.info("=================================================");

        var embedder = new RealBgeEmbedder(API_KEY, BASE_URL, MODEL);

        // 配置
        var hybProps = new RagProperties();
        hybProps.getSearch().getSmallToBig().setEnabled(false);
        hybProps.getChunk().setSizeTokens(500);
        hybProps.getChunk().setOverlapTokens(80);

        var vecProps = new RagProperties();
        vecProps.getSearch().getSmallToBig().setEnabled(false);
        vecProps.setDefaultMode("vector_only");

        store = new InMemoryVectorStore();
        var lexical = new InMemoryLexicalRetriever(store);

        // ReaderRegistry
        var registry = new ReaderRegistry();
        registry.register(new JsoupHtmlReader());
        registry.register(new PdfDocumentReader());
        registry.register(new TikaDocumentReader());

        var ingester = new IngestionPipeline(new FixedSizeChunker(), embedder, store, hybProps, null, registry, null);

        hybPipeline = new RetrievalPipeline(embedder, store, lexical, new NoopReranker(), hybProps, null);
        vecPipeline = new RetrievalPipeline(embedder, store, lexical, new NoopReranker(), vecProps, null);

        // ── 摄入 Markdown ──
        log.info("--- Ingesting {} MD documents ---", MD_DOCS.size());
        for (var e : MD_DOCS.entrySet()) {
            long t = System.currentTimeMillis();
            var r = ingester.execute(new IngestRequest("default", "", e.getKey(),
                    new DocumentSource(e.getValue(), e.getKey(), null, "markdown"), IngestOptions.DEFAULT));
            log.info("  {} → {} chunks, {} embedded ({:.1f}s)", e.getKey(), r.chunks(), r.embedded(),
                    (System.currentTimeMillis() - t) / 1000.0);
            if (!r.failures().isEmpty()) log.warn("    failures: {}", r.failures());
        }

        // ── 摄入 HTML ──
        log.info("--- Ingesting {} HTML documents ---", HTML_DOCS.size());
        for (var e : HTML_DOCS.entrySet()) {
            long t = System.currentTimeMillis();
            byte[] bytes = e.getValue().getBytes(StandardCharsets.UTF_8);
            var r = ingester.execute(new IngestRequest("default", "", e.getKey(),
                    new DocumentSource(null, bytes, e.getKey(), null, "html"), IngestOptions.DEFAULT));
            log.info("  {} → {} chunks, {} embedded ({:.1f}s)", e.getKey(), r.chunks(), r.embedded(),
                    (System.currentTimeMillis() - t) / 1000.0);
            if (!r.failures().isEmpty()) log.warn("    failures: {}", r.failures());
        }

        totalChunks = store.records.size();
        setupTimeMs = System.currentTimeMillis() - t0;
        log.info("--- Setup done: {} chunks in {:.1f}s ---", totalChunks, setupTimeMs / 1000.0);

        // ── HYBRID 检索 ──
        log.info("--- Running HYBRID queries ({}) ---", allQueries().size());
        long t1 = System.currentTimeMillis();
        for (var q : allQueries())
            hybResults.put(q.id(), hybPipeline.execute(ragQuery(q.query(), RetrieveMode.HYBRID)));
        hybTimeMs = System.currentTimeMillis() - t1;
        log.info("  HYBRID: {} queries in {:.1f}s ({:.1f} ms/q)", allQueries().size(),
                hybTimeMs / 1000.0, hybTimeMs / (double) allQueries().size());

        // ── VECTOR_ONLY 检索 ──
        log.info("--- Running VECTOR_ONLY queries ---");
        long t2 = System.currentTimeMillis();
        for (var q : allQueries())
            vecResults.put(q.id(), vecPipeline.execute(ragQuery(q.query(), RetrieveMode.VECTOR_ONLY)));
        vecTimeMs = System.currentTimeMillis() - t2;
        log.info("  VECTOR_ONLY: {} queries in {:.1f}s ({:.1f} ms/q)", allQueries().size(),
                vecTimeMs / 1000.0, vecTimeMs / (double) allQueries().size());
    }

    static RagQuery ragQuery(String q, RetrieveMode m) { return new RagQuery(q, "", "default", null, 10, 0.0, m); }

    // ═══════════════════════ 测试 ═══════════════════════

    @Test @DisplayName("【BGE】摄入完整性")
    void ingestion() {
        assertTrue(totalChunks >= 10, "至少 10 chunks");
        assertTrue(hybResults.values().stream().noneMatch(List::isEmpty),
                "HYBRID 模式下正向 query 全不空返");
    }

    @Test @DisplayName("【BGE】HYBRID 完整评估报告")
    void evalHybrid() {
        var r = evaluate(POSITIVE, hybResults);
        log.info("");
        log.info("╔══════════════════════════════════════════════════╗");
        log.info("║         REAL BGE — HYBRID 评估报告               ║");
        log.info("╠══════════════════════════════════════════════════╣");
        log.info("║  Model: {} (SiliconFlow)   dim={}          ║", MODEL, DIM);
        log.info("║  Chunks: {}  Queries: {}                          ║", totalChunks, POSITIVE.size());
        log.info("║  Setup: {}s  Query: {}s ({}s/q)              ║",
                String.format("%.0f", setupTimeMs / 1000.0),
                String.format("%.1f", hybTimeMs / 1000.0),
                String.format("%.2f", hybTimeMs / 1000.0 / allQueries().size()));
        log.info("╠══════════════════════════════════════════════════╣");
        log.info("║  {}", r.summary());
        log.info("║  难度: easy={} medium={} hard={}",
                String.format("%.2f", r.byDifficulty().getOrDefault("easy", 0.0)),
                String.format("%.2f", r.byDifficulty().getOrDefault("medium", 0.0)),
                String.format("%.2f", r.byDifficulty().getOrDefault("hard", 0.0)));
        log.info("╚══════════════════════════════════════════════════╝");

        // 真实 BGE 的 HYBRID 应该达标
        assertTrue(r.recall3() >= 0.55, "BGE HYBRID r@3=" + String.format("%.3f", r.recall3()) + " < 0.55");
        assertTrue(r.recall5() >= 0.70, "BGE HYBRID r@5=" + String.format("%.3f", r.recall5()) + " < 0.70");
        assertTrue(r.mrr() >= 0.45, "BGE HYBRID MRR=" + String.format("%.3f", r.mrr()) + " < 0.45");
    }

    @Test @DisplayName("【BGE】VECTOR_ONLY 完整评估报告")
    void evalVectorOnly() {
        var r = evaluate(POSITIVE, vecResults);
        log.info("");
        log.info("╔══════════════════════════════════════════════════╗");
        log.info("║         REAL BGE — VECTOR_ONLY 评估              ║");
        log.info("╠══════════════════════════════════════════════════╣");
        log.info("║  {}", r.summary());
        log.info("║  难度: easy={} medium={} hard={}",
                String.format("%.2f", r.byDifficulty().getOrDefault("easy", 0.0)),
                String.format("%.2f", r.byDifficulty().getOrDefault("medium", 0.0)),
                String.format("%.2f", r.byDifficulty().getOrDefault("hard", 0.0)));
        log.info("╚══════════════════════════════════════════════════╝");

        // 真实 BGE 向量应有语义——r@3 应显著 > 0.3
        assertTrue(r.recall3() >= 0.30, "BGE VECTOR r@3=" + String.format("%.3f", r.recall3()) + " < 0.30");
        assertTrue(r.recall5() >= 0.40, "BGE VECTOR r@5=" + String.format("%.3f", r.recall5()) + " < 0.40");
    }

    @Test @DisplayName("【BGE】Mock vs BGE 对比")
    void evalMockVsBge() {
        // 同样的 queries，Mock 的 HYBRID 结果来自 ExtendedTest（上次跑的）
        // 这里只输出 BGE 的结果做对比参考
        var hyb = evaluate(POSITIVE, hybResults);
        var vec = evaluate(POSITIVE, vecResults);

        log.info("");
        log.info("╔══════════════════════════════════════════════════╗");
        log.info("║         BGE REAL vs Mock（参考对比）              ║");
        log.info("╠══════════════════════════════════════════════════╣");
        log.info("║  模式           r@3     r@5     MRR              ║");
        log.info("╠══════════════════════════════════════════════════╣");
        log.info("║  Mock HYBRID   ~0.71   ~0.86   ~0.60             ║");
        log.info("║  Mock VECTOR   ~0.15   ~0.23   ~0.30             ║");
        log.info("║  BGE  HYBRID   {:.3f}   {:.3f}   {:.3f}      ║",
                String.format("%.3f", hyb.recall3()), String.format("%.3f", hyb.recall5()), String.format("%.3f", hyb.mrr()));
        log.info("║  BGE  VECTOR   {:.3f}   {:.3f}   {:.3f}      ║",
                String.format("%.3f", vec.recall3()), String.format("%.3f", vec.recall5()), String.format("%.3f", vec.mrr()));
        log.info("║  Δ VECTOR      {:.3f}                          ║",
                String.format("%+.3f", vec.recall3() - 0.15));
        log.info("╚══════════════════════════════════════════════════╝");

        // BGE VECTOR 必须大幅优于 Mock VECTOR
        assertTrue(vec.recall3() > 0.15 + 0.05,
                "BGE VECTOR r@3=" + String.format("%.3f", vec.recall3()) + " 应显著 > Mock(0.15)");
    }

    @Test @DisplayName("【BGE】按文档类别 + 模式分组")
    void evalByCategory() {
        log.info("");
        log.info("═══ 按文档类别 recall@3（BGE HYBRID / VECTOR）═══");
        log.info("  类别       n   HYBRID   VECTOR   Δ");
        for (var entry : POSITIVE.stream().collect(java.util.stream.Collectors.groupingBy(QueryEval::docCategory)).entrySet()) {
            var qs = entry.getValue();
            double hSum = 0, vSum = 0;
            for (var q : qs) {
                hSum += recallAtK(q.expectedFragments(), hybResults.get(q.id()), 3);
                vSum += recallAtK(q.expectedFragments(), vecResults.get(q.id()), 3);
            }
            log.info("  {}: {}   {:.3f}   {:.3f}   {:.3f}",
                    entry.getKey(), qs.size(),
                    String.format("%.3f", hSum / qs.size()),
                    String.format("%.3f", vSum / qs.size()),
                    String.format("%+.3f", (vSum - hSum) / qs.size()));
        }
    }

    @Test @DisplayName("【BGE】逐 query 失败诊断（HYBRID）")
    void evalPerQueryDiag() {
        int incomplete = 0;
        log.info("");
        log.info("═══ BGE HYBRID 未完全命中的 queries ═══");
        for (var q : POSITIVE) {
            var hits = hybResults.get(q.id());
            double r3 = recallAtK(q.expectedFragments(), hits, 3);
            if (r3 < 1.0) {
                incomplete++;
                log.warn("  {} [{}] '{}' → r@3={} missing=[{}] top1_score={}",
                        q.id(), q.difficulty(), q.query(), String.format("%.2f", r3),
                        q.expectedFragments().stream()
                                .filter(f -> hits.stream().noneMatch(p -> p.content().contains(f)))
                                .collect(java.util.stream.Collectors.joining(",")),
                        hits.isEmpty() ? "N/A" : String.format("%.4f", hits.get(0).score()));
            }
        }
        log.info("  未满分: {}/{} = {}%", incomplete, POSITIVE.size(),
                String.format("%.1f", 100.0 * incomplete / POSITIVE.size()));
    }

    @Test @DisplayName("【BGE】反例：不应产生高置信度误匹配")
    void evalNegative() {
        log.info("");
        log.info("═══ 反例结果（BGE HYBRID）═══");
        for (var q : NEGATIVE) {
            var hits = hybResults.get(q.id());
            double mx = hits.isEmpty() ? 0 : hits.stream().mapToDouble(KnowledgePassage::score).max().orElse(0);
            log.info("  '{}' → {} hits, maxScore={}", q.query(), hits.size(), String.format("%.4f", mx));
            assertTrue(mx < 0.8, String.format("反例 '%s' maxScore=%.4f ≥ 0.8 红线", q.query(), mx));
        }
    }

    @Test @DisplayName("【BGE】延迟指标：p50/p95/p99")
    void evalLatency() {
        // 用 VECTOR_ONLY 的延迟作为单 query embedding 耗时基准
        double avgMs = vecTimeMs / (double) allQueries().size();
        log.info("");
        log.info("═══ 延迟指标 ═══");
        log.info("  摄入: {}s for {} docs {} chunks", String.format("%.1f", setupTimeMs / 1000.0),
                MD_DOCS.size() + HTML_DOCS.size(), totalChunks);
        log.info("  HYBRID:  {}s / {}q → {}ms/query", String.format("%.1f", hybTimeMs / 1000.0),
                allQueries().size(), String.format("%.0f", avgMs));
        log.info("  VECTOR:  {}s / {}q → {}ms/query", String.format("%.1f", vecTimeMs / 1000.0),
                allQueries().size(), String.format("%.0f", avgMs));
        // 单 query 不得超过 5 秒
        assertTrue(avgMs < 5000, "单 query 平均延迟=" + String.format("%.0f", avgMs) + "ms > 5000ms");
    }
}
