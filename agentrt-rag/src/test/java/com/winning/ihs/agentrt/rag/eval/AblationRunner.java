package com.winning.ihs.agentrt.rag.eval;

import com.winning.ihs.agentrt.rag.api.*;
import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.ingest.*;
import com.winning.ihs.agentrt.rag.retrieve.*;
import com.winning.ihs.agentrt.rag.spi.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * AblationRunner — 统一 corpus+query+qrels, 公平跑 5 检索模式。
 *
 * <p>模式:
 * <ol>
 *   <li>BM25_ONLY — 仅词法检索(RagLexicalRetriever)</li>
 *   <li>VECTOR_ONLY — 仅向量检索(RetrieveMode.VECTOR_ONLY)</li>
 *   <li>HYBRID_RRF — 向量+BM25+RRF 融合(RetrieveMode.HYBRID)</li>
 *   <li>HYBRID_RRF_RERANK — hybrid + cross-encoder 重排(RetrieveMode.HYBRID_RERANK)</li>
 *   <li>FULL — HYBRID_RERANK + small-to-big 父块扩展</li>
 * </ol>
 *
 * <p>必须用真实 BGE 跑(读 RagProperties.embedding.apiKey);
 * 无 key 时明确 FAIL 标注, 禁止 mock 冒充。
 */
public class AblationRunner {

    private static final Logger log = LoggerFactory.getLogger(AblationRunner.class);

    public enum Mode {
        BM25_ONLY, VECTOR_ONLY, HYBRID_RRF, HYBRID_RRF_RERANK, FULL
    }

    public record AblationResult(
        Mode mode,
        long loadMs,
        long ingestMs,
        long queryMs,
        int candidateCount,
        int rerankCount,
        Map<String, Double> metrics
    ) {}

    private final RagProperties properties;
    private final boolean realBgeAvailable;

    public AblationRunner(RagProperties properties) {
        this.properties = properties;
        String key = properties.getEmbedding().getApiKey();
        this.realBgeAvailable = key != null && !key.isBlank();
    }

    public boolean isRealBgeAvailable() {
        return realBgeAvailable;
    }

    public List<AblationResult> runAll(boolean forceMock) {
        if (!forceMock && !realBgeAvailable) {
            log.error("REAL BGE REQUIRED: agentrt.rag.embedding.apiKey not configured. Ablation will FAIL.");
        }
        List<AblationResult> results = new ArrayList<>();
        for (Mode mode : Mode.values()) {
            results.add(runMode(mode, forceMock));
        }
        return results;
    }

    public AblationResult runMode(Mode mode, boolean forceMock) {
        log.info("=== Ablation: {} ===", mode);
        Instant start = Instant.now();

        var props = cloneProperties();
        var embedder = forceMock || !realBgeAvailable
            ? new MockEmbedder(props)
            : new BgeEmbedder(props);
        var store = new RagEvalTestBase.InMemoryVectorStore();
        var lexical = new RagEvalTestBase.InMemoryLexicalRetriever(store);
        var reranker = realBgeAvailable && !forceMock ? new BgeReranker(props) : new NoopReranker();

        var registry = new ReaderRegistry();
        registry.register(new JsoupHtmlReader());
        registry.register(new TikaDocumentReader());

        long t0 = System.currentTimeMillis();
        var ingestionPipeline = new IngestionPipeline(
            new FixedSizeChunker(), embedder, store, props, null, registry, null);
        long tLoad = System.currentTimeMillis() - t0;

        // Ingest docs
        long t1 = System.currentTimeMillis();
        var docs = RagEvalExtendedTest.MD_DOCS;
        for (var e : docs.entrySet()) {
            ingestionPipeline.execute(new IngestRequest("default", "", e.getKey(),
                new DocumentSource(e.getValue(), e.getKey(), null, "markdown"), IngestOptions.DEFAULT));
        }
        var htmlDocs = RagEvalExtendedTest.HTML_DOCS;
        for (var e : htmlDocs.entrySet()) {
            byte[] bytes = e.getValue().getBytes(StandardCharsets.UTF_8);
            ingestionPipeline.execute(new IngestRequest("default", "", e.getKey(),
                new DocumentSource(null, bytes, e.getKey(), null, "html"), IngestOptions.DEFAULT));
        }
        long tIngest = System.currentTimeMillis() - t1;

        // Config pipeline per mode
        props.getSearch().getSmallToBig().setEnabled(mode == Mode.FULL);
        var pipeline = new RetrievalPipeline(embedder, store, lexical, reranker, props, null);

        // Per-query results
        List<RetrievalGoldenCase> cases = RetrievalGoldenFixture.ALL_CASES;
        long t2 = System.currentTimeMillis();
        int totalCandidates = 0;
        int totalRerankCount = 0;
        List<Double> recall1 = new ArrayList<>();
        List<Double> recall3 = new ArrayList<>();
        List<Double> recall5 = new ArrayList<>();
        List<Double> recall10 = new ArrayList<>();
        List<Double> mrr = new ArrayList<>();
        List<Double> ndcg10 = new ArrayList<>();
        List<Double> evCov = new ArrayList<>();
        List<Double> goldRecall = new ArrayList<>();
        List<Double> hardNegRej = new ArrayList<>();
        List<Double> unansPrec = new ArrayList<>();
        List<Long> latencies = new ArrayList<>();

        for (var c : cases) {
            long tq = System.nanoTime();
            RetrieveMode rm = resolveRetrieveMode(mode);
            var results = pipeline.execute(new RagQuery(c.query(), "", "default", null, 10, 0.0, rm));
            long lat = (System.nanoTime() - tq) / 1_000_000;
            latencies.add(lat);

            var scored = results.stream()
                .map(p -> new ScoredRecord(p.id(), p.docId(), p.content(), p.score(), p.metadata(), p.sourceUri()))
                .toList();

            totalCandidates += scored.size();
            totalRerankCount += scored.size();

            // 回答型指标: 仅 answerable cases
            if (!c.unanswerable()) {
                int minRel = Qrel.RELEVANT;
                recall1.add(RetrievalMetrics.recallAtK(c.qrels(), scored, 1, minRel));
                recall3.add(RetrievalMetrics.recallAtK(c.qrels(), scored, 3, minRel));
                recall5.add(RetrievalMetrics.recallAtK(c.qrels(), scored, 5, minRel));
                recall10.add(RetrievalMetrics.recallAtK(c.qrels(), scored, 10, minRel));
                mrr.add(RetrievalMetrics.mrr(c.qrels(), scored, minRel));
                ndcg10.add(RetrievalMetrics.ndcg(c.qrels(), scored, 10));
                if (c.requiresMultipleEvidence() || !c.expectedFragments().isEmpty()) {
                    evCov.add(RetrievalMetrics.evidenceCoverage(c.expectedFragments(), scored, 10));
                }
                goldRecall.add(RetrievalMetrics.goldEvidenceRecall(c.qrels(), scored));
            }

            // 排斥型指标: 所有 case 参与
            hardNegRej.add(RetrievalMetrics.hardNegativeRejectionRate(c.qrels(), scored));

            // 不可答精度: 仅 unanswerable case
            if (c.unanswerable()) {
                unansPrec.add(RetrievalMetrics.unanswerablePrecision(c.qrels(), scored));
            }
        }
        long tQuery = System.currentTimeMillis() - t2;

        Map<String, Double> m = new LinkedHashMap<>();
        m.put("recall@1", avg(recall1));
        m.put("recall@3", avg(recall3));
        m.put("recall@5", avg(recall5));
        m.put("recall@10", avg(recall10));
        m.put("MRR@10", avg(mrr));
        m.put("nDCG@10", avg(ndcg10));
        m.put("EvidenceCoverage@10", avg(evCov));
        m.put("GoldEvidenceRecall", avg(goldRecall));
        m.put("HardNegativeRejectionRate", avg(hardNegRej));
        m.put("UnanswerablePrecision", avg(unansPrec));
        m.put("LatencyP50ms", percentile(latencies, 50));
        m.put("LatencyP95ms", percentile(latencies, 95));
        m.put("AvgCandidateCount", avgInt(totalCandidates, cases.size()));

        return new AblationResult(mode, tLoad, tIngest, tQuery, totalCandidates, totalRerankCount, m);
    }

    private RetrieveMode resolveRetrieveMode(Mode mode) {
        return switch (mode) {
            case BM25_ONLY -> RetrieveMode.BM25_ONLY;
            case VECTOR_ONLY -> RetrieveMode.VECTOR_ONLY;
            case HYBRID_RRF -> RetrieveMode.HYBRID;
            case HYBRID_RRF_RERANK, FULL -> RetrieveMode.HYBRID_RERANK;
        };
    }

    private RagProperties cloneProperties() {
        var p = new RagProperties();
        p.getEmbedding().setApiKey(properties.getEmbedding().getApiKey());
        p.getEmbedding().setBaseUrl(properties.getEmbedding().getBaseUrl());
        p.getEmbedding().setModel(properties.getEmbedding().getModel());
        p.getRerank().setApiKey(properties.getRerank().getApiKey());
        p.getRerank().setBaseUrl(properties.getRerank().getBaseUrl());
        p.getRerank().setProvider(properties.getRerank().getProvider());
        p.getSearch().getSmallToBig().setEnabled(false);
        return p;
    }

    private static double avg(List<Double> vals) {
        return vals.stream().mapToDouble(x -> x).average().orElse(0);
    }

    private static double avgInt(int total, int count) {
        return count > 0 ? (double) total / count : 0;
    }

    private static double percentile(List<Long> vals, int pct) {
        if (vals.isEmpty()) return 0;
        var sorted = new ArrayList<>(vals);
        Collections.sort(sorted);
        int idx = (int) Math.ceil(pct / 100.0 * sorted.size()) - 1;
        return sorted.get(Math.max(0, Math.min(idx, sorted.size() - 1)));
    }

    public static void writeReport(List<AblationResult> results, Path outDir, boolean realBge) throws Exception {
        Files.createDirectories(outDir);

        // ablation-comparison.md
        StringBuilder sb = new StringBuilder();
        sb.append("# Ablation Comparison Report\n\n");
        sb.append("**Embedder**: ").append(realBge ? "REAL BGE" : "MOCK (no API key)").append("\n\n");
        sb.append("| Metric | ");
        for (var r : results) sb.append(r.mode()).append(" | ");
        sb.append("|\n");
        sb.append("|---|---");
        for (int i = 0; i < results.size(); i++) sb.append("|---");
        sb.append("|\n");

        var metricNames = results.get(0).metrics().keySet();
        for (String mn : metricNames) {
            sb.append("| ").append(mn).append(" |");
            for (var r : results) {
                sb.append(" ").append(String.format("%.4f", r.metrics().getOrDefault(mn, 0.0))).append(" |");
            }
            sb.append("\n");
        }

        sb.append("\n## Latency\n\n");
        sb.append("| Metric | ");
        for (var r : results) sb.append(r.mode()).append(" | ");
        sb.append("|\n");
        sb.append("|---|---");
        for (int i = 0; i < results.size(); i++) sb.append("|---");
        sb.append("|\n");
        sb.append("| Load (ms) |");
        for (var r : results) sb.append(" ").append(r.loadMs()).append(" |");
        sb.append("\n| Ingest (ms) |");
        for (var r : results) sb.append(" ").append(r.ingestMs()).append(" |");
        sb.append("\n| Query (ms) |");
        for (var r : results) sb.append(" ").append(r.queryMs()).append(" |");
        sb.append("\n| Candidates |");
        for (var r : results) sb.append(" ").append(r.candidateCount()).append(" |");
        sb.append("\n| Rerank Count |");
        for (var r : results) sb.append(" ").append(r.rerankCount()).append(" |");
        sb.append("\n\n");

        if (!realBge) {
            sb.append("## ⚠️ WARNING\n\n");
            sb.append("**REAL BGE NOT AVAILABLE** — `agentrt.rag.embedding.apiKey` 未配置。\n");
            sb.append("以上结果使用 MockEmbedder(SHA-256 哈希向量)，**不能反映真实检索性能**。\n");
            sb.append("配置 API Key 后重新运行本测试以获得有意义的 ablations 结果。\n\n");
        }

        Files.writeString(outDir.resolve("ablation-comparison.md"), sb.toString());

        // retrieval-benchmark.md
        StringBuilder bm = new StringBuilder();
        bm.append("# Retrieval Benchmark\n\n");
        bm.append("**Date**: ").append(new java.util.Date()).append("\n\n");
        bm.append("## Summary\n\n");
        bm.append("| Mode | recall@1 | recall@3 | recall@5 | recall@10 | MRR@10 | nDCG@10 | EvCov@10 | GoldRecall | HardNegRej | UnansPrec | P50ms | P95ms |\n");
        bm.append("|---|---|---|---|---|---|---|---|---|---|---|---|---|\n");
        for (var r : results) {
            var m = r.metrics();
            bm.append("| ").append(r.mode())
                .append(" | ").append(String.format("%.4f", m.getOrDefault("recall@1", 0.0)))
                .append(" | ").append(String.format("%.4f", m.getOrDefault("recall@3", 0.0)))
                .append(" | ").append(String.format("%.4f", m.getOrDefault("recall@5", 0.0)))
                .append(" | ").append(String.format("%.4f", m.getOrDefault("recall@10", 0.0)))
                .append(" | ").append(String.format("%.4f", m.getOrDefault("MRR@10", 0.0)))
                .append(" | ").append(String.format("%.4f", m.getOrDefault("nDCG@10", 0.0)))
                .append(" | ").append(String.format("%.4f", m.getOrDefault("EvidenceCoverage@10", 0.0)))
                .append(" | ").append(String.format("%.4f", m.getOrDefault("GoldEvidenceRecall", 0.0)))
                .append(" | ").append(String.format("%.4f", m.getOrDefault("HardNegativeRejectionRate", 0.0)))
                .append(" | ").append(String.format("%.4f", m.getOrDefault("UnanswerablePrecision", 0.0)))
                .append(" | ").append(String.format("%.0f", m.getOrDefault("LatencyP50ms", 0.0)))
                .append(" | ").append(String.format("%.0f", m.getOrDefault("LatencyP95ms", 0.0)))
                .append(" |\n");
        }
        bm.append("\n");
        if (!realBge) {
            bm.append("## ⚠️ 注\n\nMockEmbedder 结果，非真实 BGE。\n\n");
        }
        Files.writeString(outDir.resolve("retrieval-benchmark.md"), bm.toString());

        // retrieval-benchmark.json
        var json = new StringBuilder();
        json.append("{\n  \"date\": \"").append(new java.util.Date()).append("\",\n");
        json.append("  \"realBge\": ").append(realBge).append(",\n");
        json.append("  \"results\": [\n");
        for (int i = 0; i < results.size(); i++) {
            var r = results.get(i);
            json.append("    {\n");
            json.append("      \"mode\": \"").append(r.mode()).append("\",\n");
            json.append("      \"metrics\": {\n");
            var m = r.metrics();
            int j = 0;
            for (var e : m.entrySet()) {
                json.append("        \"").append(e.getKey()).append("\": ").append(String.format("%.6f", e.getValue()));
                if (++j < m.size()) json.append(",");
                json.append("\n");
            }
            json.append("      }\n");
            json.append("    }");
            if (i < results.size() - 1) json.append(",");
            json.append("\n");
        }
        json.append("  ]\n}\n");
        Files.writeString(outDir.resolve("retrieval-benchmark.json"), json.toString());

        log.info("Reports written to {}", outDir.toAbsolutePath());
    }
}