package com.winning.ihs.agentrt.rag.eval;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.rag.api.*;
import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.ingest.*;
import com.winning.ihs.agentrt.rag.retrieve.BgeReranker;
import com.winning.ihs.agentrt.rag.retrieve.NoopReranker;
import com.winning.ihs.agentrt.rag.retrieve.RetrievalPipeline;
import com.winning.ihs.agentrt.rag.spi.*;
import org.junit.jupiter.api.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;

import static com.winning.ihs.agentrt.rag.eval.RagEvalTestBase.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * ★★★ RAG 生产级压测 —— 214 文档 × 179 query × 真实 BGE
 *
 * <p>数据来源：
 * <ul>
 *   <li>40 篇合成医学专业文档（4 科室 × 10 主题）</li>
 *   <li>74 篇 CMB-Clin 临床病例</li>
 *   <li>100 篇 CMB-Exam 选择题题干 + Huatuo 问答（干扰）</li>
 *   <li>179 queries（174 正 + 5 反例），来源覆盖 CMB-Exam/Huatuo/CMB-Clin/合成</li>
 * </ul>
 */
@Tag("eval")
@Tag("stress")
class RagStressTest extends RagEvalTestBase {

    private static final Logger log = LoggerFactory.getLogger(RagStressTest.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static InMemoryVectorStore store;
    private static RetrievalPipeline hybPipeline, vecPipeline;
    private static Map<String, List<KnowledgePassage>> hybResults = new LinkedHashMap<>();
    private static Map<String, List<KnowledgePassage>> vecResults = new LinkedHashMap<>();
    private static List<QueryEval> allQueries;
    private static long setupMs, hybMs, vecMs;
    private static int totalChunks, totalDocs;

    // ═══ BGE Embedder ═══

    static class RealBgeEmbedder implements RagEmbedder {
        private final HttpClient http = HttpClient.newHttpClient();
        private final String apiKey, baseUrl, model;

        RealBgeEmbedder(String apiKey, String baseUrl, String model) {
            this.apiKey = apiKey; this.baseUrl = baseUrl; this.model = model;
        }
        @Override public float[] embed(String t) {
            var b = embedBatch(List.of(t));
            return b.isEmpty() ? null : b.get(0);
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
                if (resp.statusCode() != 200) {
                    log.warn("BGE API {}: {}", resp.statusCode(),
                            resp.body().substring(0, Math.min(100, resp.body().length())));
                    return texts.stream().map(t -> (float[]) null).toList();
                }
                return parseEmbeddings(resp.body());
            } catch (Exception e) {
                log.warn("BGE API error: {}", e.getMessage());
                return texts.stream().map(t -> (float[]) null).toList();
            }
        }
        @Override public int dimension() { return 1024; }
        @Override public String modelId() { return model; }

        static String escape(String s) {
            return s.replace("\\", "\\\\").replace("\"", "\\\"")
                    .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t");
        }
        @SuppressWarnings("unchecked")
        static List<float[]> parseEmbeddings(String json) {
            try {
                var root = MAPPER.readTree(json);
                var data = root.get("data");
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
        log.info("╔══════════════════════════════════════╗");
        log.info("║  RAG 生产级压测 — 180+ queries      ║");
        log.info("║  BAAI/bge-m3 @ SiliconFlow          ║");
        log.info("╚══════════════════════════════════════╝");

        // 读取数据集
        var docsJson = new java.io.File(
                System.getProperty("user.dir") + "/../docinfos/testcase/rag/datasets/synthetic_docs/export/stress_docs.json");
        var queriesJson = new java.io.File(
                System.getProperty("user.dir") + "/../docinfos/testcase/rag/datasets/synthetic_docs/export/stress_queries.json");

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> docs = MAPPER.readValue(docsJson, List.class);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> queries = MAPPER.readValue(queriesJson, List.class);

        totalDocs = docs.size();
        log.info("读取 {} 文档, {} queries", totalDocs, queries.size());

        // 构建 Embedder + 管线
        var embedder = new RealBgeEmbedder(
                "sk-yvdwicadrwvhcarklfadyhpstyptrwxxaltnsolrtahhkysd",
                "https://api.siliconflow.cn",
                "BAAI/bge-m3");

        var props = new RagProperties();
        props.getSearch().getSmallToBig().setEnabled(true);
        props.getSearch().getSmallToBig().setAdjacentCount(1);
        props.getRerank().setEnabled(true);
        props.getRerank().setApiKey("sk-yvdwicadrwvhcarklfadyhpstyptrwxxaltnsolrtahhkysd");
        props.getChunk().setSizeTokens(500);
        props.getChunk().setOverlapTokens(80);

        var vecProps = new RagProperties();
        vecProps.getSearch().getSmallToBig().setEnabled(true);
        vecProps.getSearch().getSmallToBig().setAdjacentCount(1);
        vecProps.setDefaultMode("vector_only");

        store = new InMemoryVectorStore();
        var lexical = new InMemoryLexicalRetriever(store);
        var registry = new ReaderRegistry();
        registry.register(new JsoupHtmlReader());
        registry.register(new TikaDocumentReader());
        var ingester = new IngestionPipeline(new FixedSizeChunker(), embedder, store, props, null, registry, null);

        hybPipeline = new RetrievalPipeline(embedder, store, lexical, new BgeReranker(props), props, null);
        vecPipeline = new RetrievalPipeline(embedder, store, lexical, new BgeReranker(vecProps), vecProps, null);

        // ── 批量摄入 ──
        log.info("--- 摄入 {} 文档 ---", docs.size());
        int batchSize = 20;
        long ingestMs = 0;
        for (int i = 0; i < docs.size(); i++) {
            var d = docs.get(i);
            String title = String.valueOf(d.getOrDefault("title", "doc_" + i));
            String content = String.valueOf(d.getOrDefault("content", ""));
            if (content.isBlank()) continue;

            long t = System.currentTimeMillis();
            var r = ingester.execute(new IngestRequest("default", "", "doc_" + i,
                    new DocumentSource(content, title, null, "markdown"), IngestOptions.DEFAULT));
            ingestMs += (System.currentTimeMillis() - t);

            if ((i + 1) % batchSize == 0 || i == docs.size() - 1) {
                log.info("  [{}/{}] {} chunks, {} embedded",
                        i + 1, docs.size(), store.records.size(),
                        store.records.stream().filter(x -> x.embedding() != null).count());
            }
        }
        totalChunks = store.records.size();
        long embedCount = store.records.stream().filter(x -> x.embedding() != null).count();
        log.info("摄入完成: {} chunks, {} with embeddings, {}s",
                totalChunks, embedCount, String.format("%.1f", ingestMs / 1000.0));

        // ── 构造 query 评估集 ──
        allQueries = new ArrayList<>();
        for (var q : queries) {
            String id = String.valueOf(q.getOrDefault("id", "q"));
            String text = String.valueOf(q.getOrDefault("query", ""));
            @SuppressWarnings("unchecked")
            List<String> keywords = (List<String>) q.getOrDefault("expected_keywords", List.of());
            String src = String.valueOf(q.getOrDefault("source", "unknown"));
            String diff = src.contains("negative") ? "negative" : src.contains("Exam") ? "hard" : "medium";
            allQueries.add(new QueryEval(id, text,
                    keywords != null ? keywords : List.of(), diff, src));
        }

        setupMs = System.currentTimeMillis() - t0;
        log.info("Setup: {}s | {} docs | {} chunks | {} queries",
                String.format("%.0f", setupMs / 1000.0), totalDocs, totalChunks, allQueries.size());

        // ── HYBRID 检索 ──
        log.info("--- HYBRID retrieval {} queries ---", allQueries.size());
        long t1 = System.currentTimeMillis();
        for (var q : allQueries)
            hybResults.put(q.id(), hybPipeline.execute(
                    new RagQuery(q.query(), "", "default", null, 10, 0.0, RetrieveMode.HYBRID)));
        hybMs = System.currentTimeMillis() - t1;

        // ── VECTOR_ONLY 检索 ──
        log.info("--- VECTOR_ONLY retrieval ---");
        long t2 = System.currentTimeMillis();
        for (var q : allQueries)
            vecResults.put(q.id(), vecPipeline.execute(
                    new RagQuery(q.query(), "", "default", null, 10, 0.0, RetrieveMode.VECTOR_ONLY)));
        vecMs = System.currentTimeMillis() - t2;

        log.info("检索完成: HYBRID={}s VECTOR={}s", String.format("%.1f", hybMs/1000.0), String.format("%.1f", vecMs/1000.0));
    }

    // ═══ 测试 ═══

    @Test @DisplayName("【压测】摄入完整性")
    void ingestionCheck() {
        assertTrue(totalChunks >= 100, "至少 100 chunks, 实际=" + totalChunks);
        assertTrue(totalDocs >= 80, "至少 80 文档, 实际=" + totalDocs);
    }

    @Test @DisplayName("【压测】HYBRID 完整评估")
    void evalHybrid() {
        var pos = allQueries.stream().filter(q -> !"negative".equals(q.difficulty())).toList();
        var r = evaluate(pos, hybResults);

        log.info("\n╔══════════════════════════════════════════════╗");
        log.info("║  生产级压测 — HYBRID (BGE bge-m3)            ║");
        log.info("╠══════════════════════════════════════════════╣");
        log.info("║  Docs: {}  Chunks: {}  Queries: {}              ", totalDocs, totalChunks, pos.size());
        log.info("║  {}", r.summary());
        log.info("║  按来源:");
        for (var e : r.byCategory().entrySet())
            log.info("║    {}: r@3={}", e.getKey(), String.format("%.3f", e.getValue()));
        log.info("╚══════════════════════════════════════════════╝");

        assertTrue(r.recall3() >= 0.40, "HYBRID r@3=" + String.format("%.3f", r.recall3()) + " < 0.40");
        assertTrue(r.recall5() >= 0.50, "HYBRID r@5=" + String.format("%.3f", r.recall5()) + " < 0.50");
    }

    @Test @DisplayName("【压测】VECTOR_ONLY 完整评估")
    void evalVector() {
        var pos = allQueries.stream().filter(q -> !"negative".equals(q.difficulty())).toList();
        var r = evaluate(pos, vecResults);

        log.info("\n╔══════════════════════════════════════════════╗");
        log.info("║  生产级压测 — VECTOR_ONLY                     ║");
        log.info("╠══════════════════════════════════════════════╣");
        log.info("║  {}", r.summary());
        log.info("║  按来源:");
        for (var e : r.byCategory().entrySet())
            log.info("║    {}: r@3={}", e.getKey(), String.format("%.3f", e.getValue()));
        log.info("╚══════════════════════════════════════════════╝");

        assertTrue(r.recall3() >= 0.35, "VECTOR r@3=" + String.format("%.3f", r.recall3()) + " < 0.35");
    }

    @Test @DisplayName("【压测】HYBRID vs VECTOR 对比")
    void evalComparison() {
        var pos = allQueries.stream().filter(q -> !"negative".equals(q.difficulty())).toList();
        var hyb = evaluate(pos, hybResults);
        var vec = evaluate(pos, vecResults);

        log.info("\n═══ 模式对比 ═══");
        log.info("HYBRID:    {}", hyb.summary());
        log.info("VECTOR:    {}", vec.summary());
        log.info("Δ r@3:     {}", String.format("%+.3f", hyb.recall3() - vec.recall3()));
        log.info("Δ MRR:     {}", String.format("%+.3f", hyb.mrr() - vec.mrr()));
    }

    @Test @DisplayName("【压测】反例 — 不产生高置信度误匹配")
    void evalNegative() {
        log.info("\n═══ 反例 ═══");
        for (var q : allQueries) {
            if (!"negative".equals(q.difficulty())) continue;
            var hits = hybResults.get(q.id());
            double mx = hits.isEmpty() ? 0 : hits.stream().mapToDouble(KnowledgePassage::score).max().orElse(0);
            log.info("  '{}' → {} hits, maxScore={}", q.query(), hits.size(), String.format("%.4f", mx));
            assertTrue(mx < 0.8, String.format("反例 '%s' maxScore=%.4f≥0.8红线", q.query(), mx));
        }
    }

    @Test @DisplayName("【压测】延迟统计")
    void evalLatency() {
        int qc = allQueries.size();
        double hybQms = hybMs / (double) qc;
        double vecQms = vecMs / (double) qc;

        log.info("\n═══ 延迟统计 ═══");
        log.info("  摄入: {}s / {} docs → {} chunks", String.format("%.0f", setupMs/1000.0), totalDocs, totalChunks);
        log.info("  HYBRID:   {}s / {}q → {}ms/q", String.format("%.1f", hybMs/1000.0), qc, String.format("%.0f", hybQms));
        log.info("  VECTOR:   {}s / {}q → {}ms/q", String.format("%.1f", vecMs/1000.0), qc, String.format("%.0f", vecQms));

        assertTrue(hybQms < 5000, "单个HYBRID query > 5s: " + String.format("%.0f", hybQms) + "ms");
    }

    @Test @DisplayName("【压测】每来源 recall 明细")
    void evalBySource() {
        var pos = allQueries.stream().filter(q -> !"negative".equals(q.difficulty())).toList();
        var bySrc = pos.stream().collect(Collectors.groupingBy(QueryEval::docCategory));

        log.info("\n═══ 按来源 recall@3 ═══");
        for (var e : bySrc.entrySet()) {
            var qs = e.getValue();
            double sum = qs.stream().mapToDouble(q -> recallAtK(q.expectedFragments(), hybResults.get(q.id()), 3)).sum();
            log.info("  {}: r@3={} (n={})", e.getKey(), String.format("%.3f", sum / qs.size()), qs.size());
        }
    }

    @Test @DisplayName("【压测】逐 query 失败诊断（top 10 worst）")
    void evalWorstQueries() {
        record QScore(String id, String query, double r3, String source) {}
        var pos = allQueries.stream().filter(q -> !"negative".equals(q.difficulty())).toList();
        List<QScore> scores = new ArrayList<>();
        for (var q : pos) {
            double r3 = recallAtK(q.expectedFragments(), hybResults.get(q.id()), 3);
            scores.add(new QScore(q.id(), q.query(), r3, q.docCategory()));
        }
        scores.sort(Comparator.comparingDouble(QScore::r3));

        log.info("\n═══ 最差 15 条 query ═══");
        for (int i = 0; i < Math.min(15, scores.size()); i++) {
            var s = scores.get(i);
            log.warn("  r@3={} [{}] '{}'", String.format("%.2f", s.r3()), s.source(), trunc(s.query(), 80));
        }
    }
}
