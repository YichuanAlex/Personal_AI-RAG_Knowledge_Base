package com.winning.ihs.agentrt.rag.eval;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.rag.api.*;
import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.ingest.*;
import com.winning.ihs.agentrt.rag.retrieve.BgeReranker;
import com.winning.ihs.agentrt.rag.retrieve.PgLexicalRetriever;
import com.winning.ihs.agentrt.rag.retrieve.RetrievalPipeline;
import com.winning.ihs.agentrt.rag.spi.*;
import com.winning.ihs.agentrt.rag.store.PgVectorStore;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ★★★ 最终评估 — 真实 PG + 真实 BGE + 真实 Reranker + smallToBig ─── ──
 *
 * <p>直接连生产 PG（agttest），214 文档全量摄入后，用 PgLexicalRetriever(ts_rank)
 * 替代手写 jieba BM25，跑全链路压测。这是上线前的最后一个数字。</p>
 *
 * <p>耗时预估：8-15 分钟（取决于网络和 PG 延迟）。</p>
 */
@Tag("eval")
@Tag("pg")
class RagPgEvalTest {

    private static final Logger log = LoggerFactory.getLogger(RagPgEvalTest.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String PG_URL = "jdbc:postgresql://172.17.1.56:5432/agttest";
    private static final String PG_USER = "postgres";
    private static final String PG_PASS = "Postgres@123";

    private static PgVectorStore store;
    private static RetrievalPipeline hybPipeline, vecPipeline;
    private static List<RagEvalTestBase.QueryEval> allQueries;
    private static Map<String, List<KnowledgePassage>> hybResults = new LinkedHashMap<>();
    private static Map<String, List<KnowledgePassage>> vecResults = new LinkedHashMap<>();
    private static long setupMs, hybMs, vecMs;
    private static int totalDocs, totalChunks;
    private static String testCollection; // 唯一 collection，避免污染

    // ═══ BGE Embedder ═══

    static class RealBgeEmbedder implements RagEmbedder {
        private final HttpClient http = HttpClient.newHttpClient();
        private final String apiKey, baseUrl, model;
        RealBgeEmbedder(String apiKey, String baseUrl, String model) {
            this.apiKey = apiKey; this.baseUrl = baseUrl; this.model = model;
        }
        @Override public float[] embed(String t) {
            var b = embedBatch(List.of(t)); return b.isEmpty() ? null : b.get(0);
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
                var req = HttpRequest.newBuilder()
                        .uri(URI.create(baseUrl + "/v1/embeddings"))
                        .header("Authorization", "Bearer " + apiKey)
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                        .build();
                var resp = http.send(req, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() != 200) return texts.stream().map(t -> (float[]) null).toList();
                return parse(resp.body());
            } catch (Exception e) { return texts.stream().map(t -> (float[]) null).toList(); }
        }
        @Override public int dimension() { return 1024; }
        @Override public String modelId() { return model; }
        static String escape(String s) {
            return s.replace("\\","\\\\").replace("\"","\\\"").replace("\n","\\n").replace("\r","\\r").replace("\t","\\t");
        }
        static List<float[]> parse(String json) {
            try {
                var root = MAPPER.readTree(json); var data = root.get("data");
                if (data == null) return List.of();
                List<float[]> res = new ArrayList<>();
                for (int i = 0; i < data.size(); i++) {
                    var emb = data.get(i).get("embedding");
                    float[] vec = new float[emb.size()];
                    for (int j = 0; j < emb.size(); j++) vec[j] = emb.get(j).floatValue();
                    res.add(vec);
                }
                return res;
            } catch (Exception e) { return List.of(); }
        }
    }

    // ═══ Setup ═══

    @BeforeAll
    static void setUp() throws Exception {
        long t0 = System.currentTimeMillis();
        testCollection = "eval_" + System.currentTimeMillis();
        log.info("╔══════════════════════════════════════════╗");
        log.info("║  最终评估 — PG ts_rank + BGE + Reranker ║");
        log.info("║  DB: {}  ║", PG_URL);
        log.info("║  Collection: {}                   ║", testCollection);
        log.info("╚══════════════════════════════════════════╝");

        // 加载数据集
        var docsJson = new java.io.File(System.getProperty("user.dir")
                + "/../docinfos/testcase/rag/datasets/synthetic_docs/export/stress_docs.json");
        var queriesJson = new java.io.File(System.getProperty("user.dir")
                + "/../docinfos/testcase/rag/datasets/synthetic_docs/export/stress_queries.json");

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> docs = MAPPER.readValue(docsJson, List.class);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> queries = MAPPER.readValue(queriesJson, List.class);
        totalDocs = docs.size();
        String ts = String.valueOf(testCollection.hashCode()).substring(0, 6);
        log.info("读取 {} 文档, {} queries, idPrefix=pgdoc_{}_", totalDocs, queries.size(), ts);

        // PG DataSource
        var ds = new HikariDataSource();
        ds.setJdbcUrl(PG_URL);
        ds.setUsername(PG_USER);
        ds.setPassword(PG_PASS);
        ds.setPoolName("rag-eval-pool");
        ds.setMinimumIdle(1);
        ds.setMaximumPoolSize(3);

        // 组件
        var embedder = new RealBgeEmbedder(
                "sk-yvdwicadrwvhcarklfadyhpstyptrwxxaltnsolrtahhkysd",
                "https://api.siliconflow.cn", "BAAI/bge-m3");

        var props = new RagProperties();
        props.getSearch().getSmallToBig().setEnabled(true);
        props.getSearch().getSmallToBig().setAdjacentCount(1);
        props.setTopK(10);
        props.setMinScore(0.0);
        props.getRerank().setEnabled(true);
        props.getRerank().setApiKey("sk-yvdwicadrwvhcarklfadyhpstyptrwxxaltnsolrtahhkysd");

        var vecProps = new RagProperties();
        vecProps.getSearch().getSmallToBig().setEnabled(true);
        vecProps.getSearch().getSmallToBig().setAdjacentCount(1);
        vecProps.setTopK(10);
        vecProps.setMinScore(0.0);
        vecProps.setDefaultMode("vector_only");

        store = new PgVectorStore(props, ds);
        var lexical = new PgLexicalRetriever(store);
        var registry = new ReaderRegistry();
        registry.register(new JsoupHtmlReader());
        registry.register(new TikaDocumentReader());
        var ingester = new IngestionPipeline(new FixedSizeChunker(), embedder, store, props, null, registry, null);

        hybPipeline = new RetrievalPipeline(embedder, store, lexical, new BgeReranker(props), props, null);
        vecPipeline = new RetrievalPipeline(embedder, store, lexical, new BgeReranker(vecProps), vecProps, null);

        // 清空测试 collection
        log.info("--- 清空 collection: {} ---", testCollection);

        // ── 批量摄入 ──
        log.info("--- 摄入 {} 文档 ---", docs.size());
        long ingestMs = 0;
        int batchSize = 10;
        for (int i = 0; i < docs.size(); i++) {
            var d = docs.get(i);
            String title = String.valueOf(d.getOrDefault("title", "doc_" + i));
            String content = String.valueOf(d.getOrDefault("content", ""));
            if (content.isBlank()) continue;

            long t = System.currentTimeMillis();
            ingester.execute(new IngestRequest(testCollection, "", "pgdoc_" + ts + "_" + i,
                    new DocumentSource(content, title, null, "markdown"), IngestOptions.DEFAULT));
            ingestMs += (System.currentTimeMillis() - t);

            if ((i + 1) % batchSize == 0 || i == docs.size() - 1) {
                log.info("  [{}/{}] {}s elapsed", i + 1, docs.size(), String.format("%.0f", ingestMs / 1000.0));
            }
        }

        // 查 chunk 数量
        totalChunks = countChunks(ds, testCollection);
        log.info("摄入完成: {} chunks, {}s", totalChunks, String.format("%.0f", ingestMs / 1000.0));

        // ── 构造评估集 ──
        allQueries = new ArrayList<>();
        for (var q : queries) {
            String id = String.valueOf(q.getOrDefault("id", "q"));
            String text = String.valueOf(q.getOrDefault("query", ""));
            @SuppressWarnings("unchecked")
            List<String> keywords = (List<String>) q.getOrDefault("expected_keywords", List.of());
            String src = String.valueOf(q.getOrDefault("source", "unknown"));
            String diff = src.contains("negative") ? "negative" : src.contains("Exam") ? "hard" : "medium";
            allQueries.add(new RagEvalTestBase.QueryEval(id, text,
                    keywords != null ? keywords : List.of(), diff, src));
        }

        setupMs = System.currentTimeMillis() - t0;
        log.info("Setup: {}s | {} chunks | {} queries", String.format("%.0f", setupMs / 1000.0), totalChunks, allQueries.size());

        // ── HYBRID 检索 ──
        log.info("--- HYBRID 检索 {} queries (PG ts_rank) ---", allQueries.size());
        long t1 = System.currentTimeMillis();
        for (var q : allQueries)
            hybResults.put(q.id(), hybPipeline.execute(
                    new RagQuery(q.query(), "", testCollection, null, 10, 0.0, RetrieveMode.HYBRID)));
        hybMs = System.currentTimeMillis() - t1;

        // ── VECTOR_ONLY 检索 ──
        log.info("--- VECTOR_ONLY 检索 ---");
        long t2 = System.currentTimeMillis();
        for (var q : allQueries)
            vecResults.put(q.id(), vecPipeline.execute(
                    new RagQuery(q.query(), "", testCollection, null, 10, 0.0, RetrieveMode.VECTOR_ONLY)));
        vecMs = System.currentTimeMillis() - t2;

        log.info("检索完成: HYBRID={}s VECTOR={}s", String.format("%.1f", hybMs / 1000.0), String.format("%.1f", vecMs / 1000.0));
    }

    @AfterAll
    static void tearDown() {
        log.info("--- 清理 collection: {} ---", testCollection);
        // 不清理，保留给人工复查
    }

    // ═══ 测试 ═══

    @Test @DisplayName("【PG压测】HYBRID 最终报告 (PG ts_rank + BGE + Reranker)")
    void evalHybridPg() {
        var pos = allQueries.stream().filter(q -> !"negative".equals(q.difficulty())).toList();
        var r = RagEvalTestBase.evaluate(pos, hybResults);

        log.info("");
        log.info("╔══════════════════════════════════════════════════╗");
        log.info("║         ★ 最终评估 — PG Hybrid ★                ║");
        log.info("╠══════════════════════════════════════════════════╣");
        log.info("║  Docs: {}  Chunks: {}  Queries: {}                  ", totalDocs, totalChunks, pos.size());
        log.info("║  {}", r.summary());
        log.info("║  难度: easy={} medium={} hard={}",
                fmt(r.byDifficulty().getOrDefault("easy", 0.0)),
                fmt(r.byDifficulty().getOrDefault("medium", 0.0)),
                fmt(r.byDifficulty().getOrDefault("hard", 0.0)));
        log.info("║  CMB-Clin: r@3={}", fmt(r.byCategory().getOrDefault("CMB-Clin", 0.0)));
        log.info("║  CMB-Exam: r@3={}", fmt(r.byCategory().getOrDefault("CMB-Exam", 0.0)));
        log.info("╚══════════════════════════════════════════════════╝");
    }

    @Test @DisplayName("【PG压测】VECTOR_ONLY 最终报告")
    void evalVectorPg() {
        var pos = allQueries.stream().filter(q -> !"negative".equals(q.difficulty())).toList();
        var r = RagEvalTestBase.evaluate(pos, vecResults);

        log.info("");
        log.info("╔══════════════════════════════════════════════════╗");
        log.info("║         ★ 最终评估 — PG VECTOR ★                 ║");
        log.info("╠══════════════════════════════════════════════════╣");
        log.info("║  {}", r.summary());
        log.info("║  CMB-Clin: r@3={}", fmt(r.byCategory().getOrDefault("CMB-Clin", 0.0)));
        log.info("╚══════════════════════════════════════════════════╝");
    }

    @Test @DisplayName("【PG压测】PG ts_rank vs 手写 BM25 对比")
    void evalPgVsMockComparison() {
        var pos = allQueries.stream().filter(q -> !"negative".equals(q.difficulty())).toList();
        var hyb = RagEvalTestBase.evaluate(pos, hybResults);
        var vec = RagEvalTestBase.evaluate(pos, vecResults);

        log.info("");
        log.info("╔══════════════════════════════════════════════════╗");
        log.info("║         PG 真实环境 — 最终对比                    ║");
        log.info("╠══════════════════════════════════════════════════╣");
        log.info("║  模式        r@3     r@5     MRR                  ║");
        log.info("╠══════════════════════════════════════════════════╣");
        log.info("║  PG HYBRID   {:.3f}   {:.3f}   {:.3f}",
                hyb.recall3(), hyb.recall5(), hyb.mrr());
        log.info("║  PG VECTOR   {:.3f}   {:.3f}   {:.3f}",
                vec.recall3(), vec.recall5(), vec.mrr());
        log.info("║  ──────────────────────────────────────────       ║");
        log.info("║  手写BM25 HYBRID  ~0.235  ~0.276  ~0.429          ║");
        log.info("║  手写BM25 VECTOR  ~0.183  ~0.213  ~0.365          ║");
        log.info("║  ──────────────────────────────────────────       ║");
        log.info("║  Δ PG HYBRID    {:.3f}", fmtDelta(hyb.recall3() - 0.235));
        log.info("║  Δ PG VECTOR    {:.3f}", fmtDelta(vec.recall3() - 0.183));
        log.info("╚══════════════════════════════════════════════════╝");

        var clin = pos.stream().filter(q -> "CMB-Clin".equals(q.docCategory())).toList();
        var clinHyb = RagEvalTestBase.evaluate(clin, hybResults);
        var clinVec = RagEvalTestBase.evaluate(clin, vecResults);
        log.info("  CMB-Clin PG HYBRID r@3={}  PG VECTOR r@3={}",
                fmt(clinHyb.recall3()), fmt(clinVec.recall3()));
    }

    @Test @DisplayName("【PG压测】反例安全红线")
    void evalNegative() {
        log.info("\n═══ 反例 (PG) ═══");
        for (var q : allQueries) {
            if (!"negative".equals(q.difficulty())) continue;
            var hits = hybResults.get(q.id());
            double mx = hits.isEmpty() ? 0 : hits.stream().mapToDouble(KnowledgePassage::score).max().orElse(0);
            log.info("  '{}' → {} hits, maxScore={}", q.query(), hits.size(), fmt4(mx));
            assertTrue(mx < 0.8, "反例 maxScore=" + mx + " ≥ 0.8 红线");
        }
    }

    @Test @DisplayName("【PG压测】延迟统计")
    void evalLatency() {
        int qc = allQueries.size();
        log.info("\n═══ PG 延迟统计 ═══");
        log.info("  摄入: {}s / {} docs → {} chunks (BGE API)", String.format("%.0f", setupMs / 1000.0), totalDocs, totalChunks);
        log.info("  PG HYBRID:   {}s / {}q → {}ms/q", String.format("%.1f", hybMs / 1000.0), qc, String.format("%.0f", hybMs / (double) qc));
        log.info("  PG VECTOR:   {}s / {}q → {}ms/q", String.format("%.1f", vecMs / 1000.0), qc, String.format("%.0f", vecMs / (double) qc));
    }

    @Test @DisplayName("【PG压测】CMB-Clin 纯净数字 (去掉 CMB-Exam)")
    void evalCmbClinOnly() {
        var clin = allQueries.stream().filter(q -> "CMB-Clin".equals(q.docCategory())).toList();
        var hyb = RagEvalTestBase.evaluate(clin, hybResults);
        var vec = RagEvalTestBase.evaluate(clin, vecResults);

        log.info("");
        log.info("╔══════════════════════════════════════════════════╗");
        log.info("║    ★ CMB-Clin 纯净评估 (74 queries) ★            ║");
        log.info("╠══════════════════════════════════════════════════╣");
        log.info("║  PG HYBRID:  {}", hyb.summary());
        log.info("║  PG VECTOR:  {}", vec.summary());
        log.info("║  ──────────────────────────────────────────       ║");
        log.info("║  手写BM25 HYBRID  ~0.48                           ║");
        log.info("║  手写BM25 VECTOR  ~0.27                           ║");
        log.info("╚══════════════════════════════════════════════════╝");
    }

    @Test @DisplayName("【PG压测】逐 query 最差 10 条诊断")
    void evalWorst() {
        record QS(String id, String q, double r3, String s) {}
        var pos = allQueries.stream().filter(q -> !"negative".equals(q.difficulty())).toList();
        List<QS> scores = new ArrayList<>();
        for (var q : pos)
            scores.add(new QS(q.id(), q.query(),
                    RagEvalTestBase.recallAtK(q.expectedFragments(), hybResults.get(q.id()), 3), q.docCategory()));
        scores.sort(Comparator.comparingDouble(QS::r3));

        log.info("\n═══ 最差 10 条 (PG HYBRID) ═══");
        for (int i = 0; i < Math.min(10, scores.size()); i++) {
            var s = scores.get(i);
            log.warn("  r@3={} [{}] '{}'", fmt2(s.r3()), s.s(), RagEvalTestBase.trunc(s.q(), 70));
        }
    }

    // ═══ helpers ═══

    static String fmt(double v) { return String.format("%.3f", v); }
    static String fmt2(double v) { return String.format("%.2f", v); }
    static String fmt4(double v) { return String.format("%.4f", v); }
    static String fmtDelta(double v) { return String.format("%+.3f", v); }

    static int countChunks(javax.sql.DataSource ds, String collection) {
        try (var c = ds.getConnection();
             var ps = c.prepareStatement("SELECT count(*) FROM agentrt_knowledge_chunk WHERE collection=?")) {
            ps.setString(1, collection);
            try (var rs = ps.executeQuery()) { if (rs.next()) return rs.getInt(1); }
        } catch (Exception e) { log.warn("countChunks failed: {}", e.getMessage()); }
        return 0;
    }
}
