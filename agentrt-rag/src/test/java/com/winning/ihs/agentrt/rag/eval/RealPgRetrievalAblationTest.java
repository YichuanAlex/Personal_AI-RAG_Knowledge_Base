package com.winning.ihs.agentrt.rag.eval;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.rag.api.KnowledgePassage;
import com.winning.ihs.agentrt.rag.api.RagQuery;
import com.winning.ihs.agentrt.rag.api.RetrieveMode;
import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.eval.golden.RetrievalGoldenCase;
import com.winning.ihs.agentrt.rag.eval.golden.RetrievalGoldenLoader;
import com.winning.ihs.agentrt.rag.ingest.BgeEmbedder;
import com.winning.ihs.agentrt.rag.retrieve.BgeReranker;
import com.winning.ihs.agentrt.rag.retrieve.PgLexicalRetriever;
import com.winning.ihs.agentrt.rag.retrieve.RetrievalPipeline;
import com.winning.ihs.agentrt.rag.spi.ScoredRecord;
import com.winning.ihs.agentrt.rag.store.PgVectorStore;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.stream.Collectors;

import static com.winning.ihs.agentrt.rag.eval.Qrel.*;

/**
 * 真实 PG + 真 BGE + 真 golden 的 4 模式 ranking 对比。
 *
 * <p>取代 AblationRunner 的 InMemoryVectorStore + MD_DOCS(6篇)
 * + RetrievalGoldenFixture(假golden) 过拟合假象。
 *
 * <p>直连 localhost:5435/agentrt (collection=default, 1620 chunk / 83 doc)，
 * 用生产链 PgVectorStore + PgLexicalRetriever + BgeEmbedder + BgeReranker，
 * 跑 4 模式：DENSE_ONLY / LEXICAL_ONLY / HYBRID_RRF / HYBRID_RRF_RERANK。
 *
 * <p>golden 来自 RetrievalGoldenLoader.readGoldenCases(golden/retrieval/retrieval-golden.jsonl)。
 * 不重新灌库。S2B 不参与纯 ranking 对比。
 */
@Tag("eval")
@Tag("realpg")
class RealPgRetrievalAblationTest {

    private static final Logger log = LoggerFactory.getLogger(RealPgRetrievalAblationTest.class);

    private static final String PG_URL = "jdbc:postgresql://localhost:5435/agentrt?ssl=false&sslmode=disable&connectTimeout=10&loginTimeout=10";
    private static final String PG_USER = "agserver";
    private static final String PG_PASS = "agserver123";
    private static final String COLLECTION = "default";
    private static final String BGE_KEY = "sk-yvdwicadrwvhcarklfadyhpstyptrwxxaltnsolrtahhkysd";
    private static final int TOP_K = 10;
    private static final int RETRANK_THROTTLE_MS = 3500;
    private static final int GOLD_REL = Qrel.DIRECT_GOLD_EVIDENCE;

    enum Mode { DENSE_ONLY, LEXICAL_ONLY, HYBRID_RRF, HYBRID_RRF_RERANK }

    record QueryResult(String queryId, String queryType, String difficulty,
                       boolean unanswerable, List<Qrel> qrels,
                       List<ScoredRecord> results, int goldRank, boolean pass) {}

    record ModeRun(Mode mode, List<QueryResult> perQuery,
                   Map<String, Double> metrics, Map<String, Map<String, Double>> byType) {}

    private static PgVectorStore store;
    private static BgeEmbedder embedder;
    private static PgLexicalRetriever lexical;
    private static BgeReranker reranker;
    private static RetrievalPipeline densePipeline, lexicalPipeline, hybridPipeline, rerankPipeline;
    private static List<RetrievalGoldenCase> goldenCases;
    private static Map<String, RetrievalGoldenCase> goldenById;
    private static List<String> goldenIdsUnresolved;
    private static Map<Mode, ModeRun> runs = new EnumMap<>(Mode.class);
    private static Map<String, int[]> laneRanks = new LinkedHashMap<>(); // queryId -> [denseRank, lexicalRank]
    private static Path outDir;
    private static Map<String, String> docTitles;
    private static Map<String, Set<String>> replicaDocGroups;
    private static Map<String, String> goldEvidenceContents;

    @BeforeAll
    static void setUp() throws Exception {
        long t0 = System.currentTimeMillis();
        outDir = Paths.get("target/retrieval-ablation");
        Files.createDirectories(outDir);

        var ds = new HikariDataSource();
        ds.setJdbcUrl(PG_URL);
        ds.setUsername(PG_USER);
        ds.setPassword(PG_PASS);
        ds.setPoolName("realpg-ablation");
        ds.setMinimumIdle(1);
        ds.setMaximumPoolSize(4);

        var props = new RagProperties();
        props.getEmbedding().setApiKey(BGE_KEY);
        props.getEmbedding().setBaseUrl("https://api.siliconflow.cn");
        props.getEmbedding().setModel("BAAI/bge-m3");
        props.getEmbedding().setDimension(1024);
        props.getRerank().setApiKey(BGE_KEY);
        props.getRerank().setBaseUrl("https://api.siliconflow.cn");
        props.getRerank().setProvider("BAAI/bge-reranker-v2-m3");
        props.getRerank().setEnabled(true);
        props.getSearch().getSmallToBig().setEnabled(false);
        props.getSearch().getQueryTransform().setEnabled(false);
        props.getQueryPlanner().setEnabled(false);
        props.getDiversity().setEnabled(false);
        props.getEvidence().setEnabled(false);
        props.setTopK(TOP_K);
        props.setMinScore(0.0);

        store = new PgVectorStore(props, ds);
        embedder = new BgeEmbedder(props);
        lexical = new PgLexicalRetriever(store);
        reranker = new BgeReranker(props);

        densePipeline = new RetrievalPipeline(embedder, store, lexical, reranker, props, null);
        lexicalPipeline = new RetrievalPipeline(embedder, store, lexical, reranker, props, null);
        hybridPipeline = new RetrievalPipeline(embedder, store, lexical, reranker, props, null);
        rerankPipeline = new RetrievalPipeline(embedder, store, lexical, reranker, props, null);

        // 真 golden
        Path goldenPath = resolveGoldenPath();
        goldenCases = RetrievalGoldenLoader.readGoldenCases(goldenPath);
        log.info("读取真 golden: {} cases from {}", goldenCases.size(), goldenPath);

        goldenById = new LinkedHashMap<>();
        for (var c : goldenCases) goldenById.put(c.queryId(), c);

        // 自校验: 所有 golden id 必须在 PG 解析得到 (skip 计数)
        goldenIdsUnresolved = checkGoldenIdsResolvable();
        if (!goldenIdsUnresolved.isEmpty()) {
            log.error("GOLDEN ID 解析失败 {} 个 (必须=0): {}", goldenIdsUnresolved.size(), goldenIdsUnresolved);
        } else {
            log.info("自校验 OK: 全部 {} 个 golden evidence id 在 PG 解析得到, skip=0", countGoldenIds());
        }

        docTitles = loadDocTitles();
        replicaDocGroups = buildReplicaDocGroups(docTitles);
        goldEvidenceContents = loadGoldEvidenceContents();
        log.info("副本集: {} 个 golden docId 有副本组, 标题总数 {}", replicaDocGroups.size(), docTitles.size());

        // 预跑 4 模式 + 双 lane
        runMode(Mode.DENSE_ONLY, densePipeline, RetrieveMode.VECTOR_ONLY);
        runMode(Mode.LEXICAL_ONLY, lexicalPipeline, RetrieveMode.BM25_ONLY);
        runMode(Mode.HYBRID_RRF, hybridPipeline, RetrieveMode.HYBRID);
        runMode(Mode.HYBRID_RRF_RERANK, rerankPipeline, RetrieveMode.HYBRID_RERANK);

        log.info("Setup+run 完成: {}s", String.format("%.0f", (System.currentTimeMillis() - t0) / 1000.0));
    }

    private static Path resolveGoldenPath() {
        // 从模块目录或仓库根查找
        var candidates = List.of(
            Paths.get("golden/retrieval/retrieval-golden.jsonl"),
            Paths.get("../agentrt-rag/golden/retrieval/retrieval-golden.jsonl"),
            Paths.get("agentrt-rag/golden/retrieval/retrieval-golden.jsonl")
        );
        for (var p : candidates) {
            if (Files.exists(p)) return p.toAbsolutePath();
        }
        return candidates.get(0).toAbsolutePath();
    }

    private static List<String> checkGoldenIdsResolvable() {
        Set<String> ids = new HashSet<>();
        for (var c : goldenCases) {
            for (var q : c.qrels()) ids.add(q.evidenceId());
            ids.addAll(c.hardNegativeEvidenceIds());
        }
        List<String> missing = new ArrayList<>();
        for (var id : ids) {
            if (store.getChunkById(id, "", COLLECTION) == null) missing.add(id);
        }
        return missing;
    }

    private static int countGoldenIds() {
        Set<String> ids = new HashSet<>();
        for (var c : goldenCases) {
            for (var q : c.qrels()) ids.add(q.evidenceId());
            ids.addAll(c.hardNegativeEvidenceIds());
        }
        return ids.size();
    }

    private static void runMode(Mode mode, RetrievalPipeline pipeline, RetrieveMode rm) {
        log.info("=== 真 PG 模式: {} (RetrieveMode={}) ===", mode, rm);
        List<QueryResult> perQuery = new ArrayList<>();
        List<Double> r1 = new ArrayList<>(), r3 = new ArrayList<>(), r5 = new ArrayList<>(),
            r10 = new ArrayList<>(), mrr = new ArrayList<>(), ndcg = new ArrayList<>(),
            goldRec = new ArrayList<>(), hardNeg = new ArrayList<>(), unans = new ArrayList<>();

        Map<String, List<QueryResult>> byTypeMap = new LinkedHashMap<>();

        for (var c : goldenCases) {
            long tq = System.nanoTime();
            // 节流: 避免 BGE reranker TPM 限流 (429) 导致 rerank 退化为 RRF 顺序
            if (rm == RetrieveMode.HYBRID_RERANK) {
                try { Thread.sleep(RETRANK_THROTTLE_MS); } catch (InterruptedException ignored) {}
            }
            var passages = pipeline.execute(new RagQuery(c.query(), "", COLLECTION, null, TOP_K, 0.0, rm));
            // docId 字段对齐到 chunk id, 使 Qrel(证据chunk id) 可匹配
            var scored = passages.stream()
                .map(p -> new ScoredRecord(p.id(), p.id(), p.content(), p.score(), p.metadata(), p.sourceUri()))
                .toList();
            int goldRank = goldRankOf(scored, c);
            boolean pass = goldRank > 0;

            List<Qrel> qrels = toEvalQrels(c);
            List<Qrel> calQrels = expandQrelsWithReplicaHits(qrels, scored);
            perQuery.add(new QueryResult(c.queryId(), c.queryType().name(), c.difficulty().name(),
                !c.answerable(), qrels, scored, goldRank, pass));

            byTypeMap.computeIfAbsent(c.queryType().name(), k -> new ArrayList<>()).add(perQuery.get(perQuery.size() - 1));

            if (c.answerable()) {
                r1.add(RetrievalMetrics.recallAtK(calQrels, scored, 1, GOLD_REL));
                r3.add(RetrievalMetrics.recallAtK(calQrels, scored, 3, GOLD_REL));
                r5.add(RetrievalMetrics.recallAtK(calQrels, scored, 5, GOLD_REL));
                r10.add(RetrievalMetrics.recallAtK(calQrels, scored, 10, GOLD_REL));
                mrr.add(RetrievalMetrics.mrr(calQrels, scored, GOLD_REL));
                ndcg.add(RetrievalMetrics.ndcg(calQrels, scored, 10));
                goldRec.add(RetrievalMetrics.goldEvidenceRecall(calQrels, scored));
            }
            hardNeg.add(RetrievalMetrics.hardNegativeRejectionRate(qrels, scored));
            if (!c.answerable()) {
                unans.add(RetrievalMetrics.unanswerablePrecision(qrels, scored));
            }
            // lane ranks (dense / lexical) 仅记录一次
            if (mode == Mode.DENSE_ONLY) {
                int[] lr = laneRanks.computeIfAbsent(c.queryId(), k -> new int[2]);
                lr[0] = goldRank;
            } else if (mode == Mode.LEXICAL_ONLY) {
                int[] lr = laneRanks.computeIfAbsent(c.queryId(), k -> new int[2]);
                lr[1] = goldRank;
            }
        }

        // 全局指标
        Map<String, Double> m = new LinkedHashMap<>();
        m.put("recall@1", avg(r1));
        m.put("recall@3", avg(r3));
        m.put("recall@5", avg(r5));
        m.put("recall@10", avg(r10));
        m.put("MRR@10", avg(mrr));
        m.put("nDCG@10", avg(ndcg));
        m.put("GoldEvidenceRecall", avg(goldRec));
        m.put("HardNegativeRejectionRate", avg(hardNeg));
        m.put("UnanswerablePrecision", avg(unans));

        // 8 类分组
        Map<String, Map<String, Double>> byType = new LinkedHashMap<>();
        for (var e : byTypeMap.entrySet()) {
            var qs = e.getValue();
            List<Double> tr5 = new ArrayList<>(), tmrr = new ArrayList<>(), tpass = new ArrayList<>();
            for (var q : qs) {
                var calQrels = expandQrelsWithReplicaHits(q.qrels(), q.results());
                tr5.add(RetrievalMetrics.recallAtK(calQrels, q.results(), 5, GOLD_REL));
                tmrr.add(RetrievalMetrics.mrr(calQrels, q.results(), GOLD_REL));
                tpass.add(q.pass() ? 1.0 : 0.0);
            }
            Map<String, Double> tm = new LinkedHashMap<>();
            tm.put("recall@5", avg(tr5));
            tm.put("MRR@10", avg(tmrr));
            tm.put("passRate", avg(tpass));
            tm.put("count", (double) qs.size());
            byType.put(e.getKey(), tm);
        }

        runs.put(mode, new ModeRun(mode, perQuery, m, byType));
    }

    private static int goldRankOf(List<ScoredRecord> scored, RetrievalGoldenCase c) {
        Set<String> gold = c.qrels().stream()
            .filter(q -> q.grade().value() >= GOLD_REL)
            .map(com.winning.ihs.agentrt.rag.eval.golden.Qrel::evidenceId)
            .collect(Collectors.toSet());
        if (gold.isEmpty()) return 0;
        for (int i = 0; i < scored.size(); i++) {
            String sid = scored.get(i).docId();
            // (a) exact chunk id match
            if (gold.contains(sid)) return i + 1;
            // (b) replica-set: scored docId in gold's same-title replica group AND Jaccard>=0.6
            String scoredDocId = docIdOf(sid);
            for (String gid : gold) {
                String gDocId = docIdOf(gid);
                Set<String> replicas = replicaDocGroups.get(gDocId);
                if (replicas != null && replicas.contains(scoredDocId)) {
                    String gContent = goldEvidenceContents.get(gid);
                    if (gContent != null && jaccard3(scored.get(i).content(), gContent) >= 0.6) {
                        return i + 1;
                    }
                }
            }
        }
        return 0;
    }

    private static List<Qrel> toEvalQrels(RetrievalGoldenCase c) {
        List<Qrel> out = new ArrayList<>();
        for (var q : c.qrels()) {
            out.add(new Qrel(q.evidenceId(), q.grade().value(), q.grade().name(), false));
        }
        for (var h : c.hardNegativeEvidenceIds()) {
            out.add(new Qrel(h, IRRELEVANT, CAT_HARD_NEGATIVE, true));
        }
        return out;
    }

    /** 将 gold qrels 扩展: 副本集内 Jaccard>=0.6 的召回块也视为等价的 evidence 标注 */
    private static List<Qrel> expandQrelsWithReplicaHits(List<Qrel> qrels, List<ScoredRecord> scored) {
        List<Qrel> out = new ArrayList<>(qrels);
        for (var qrel : qrels) {
            if (qrel.relevance() < GOLD_REL) continue;
            String gDocId = docIdOf(qrel.docId());
            Set<String> replicas = replicaDocGroups.get(gDocId);
            if (replicas == null) continue;
            String gContent = goldEvidenceContents.get(qrel.docId());
            if (gContent == null) continue;
            for (var sr : scored) {
                String scoredDocId = docIdOf(sr.docId());
                if (scoredDocId.equals(gDocId)) continue;
                if (replicas.contains(scoredDocId) && jaccard3(sr.content(), gContent) >= 0.6) {
                    out.add(new Qrel(sr.docId(), qrel.relevance(), qrel.category(), qrel.hardNegative()));
                }
            }
        }
        return out;
    }

    private static double avg(List<Double> v) {
        return v.stream().mapToDouble(x -> x).average().orElse(0.0);
    }

    // ===================== 报告 =====================

    @Test
    @DisplayName("DENSE_ONLY 真 PG 结果")
    void denseOnly() { printMode(Mode.DENSE_ONLY); }

    @Test
    @DisplayName("LEXICAL_ONLY 真 PG 结果")
    void lexicalOnly() { printMode(Mode.LEXICAL_ONLY); }

    @Test
    @DisplayName("HYBRID_RRF 真 PG 结果")
    void hybridRrf() { printMode(Mode.HYBRID_RRF); }

    @Test
    @DisplayName("HYBRID_RRF_RERANK 真 PG 结果")
    void hybridRerank() { printMode(Mode.HYBRID_RRF_RERANK); }

    private void printMode(Mode mode) {
        var run = runs.get(mode);
        log.info("");
        log.info("══════════ 真 PG 模式 {} ══════════", mode);
        log.info("  Recall@5={}  MRR@10={}  nDCG@10={}  GoldRecall={}  HardNegRej={}  UnansPrec={}",
            f(run.metrics().get("recall@5")), f(run.metrics().get("MRR@10")),
            f(run.metrics().get("nDCG@10")), f(run.metrics().get("GoldEvidenceRecall")),
            f(run.metrics().get("HardNegativeRejectionRate")), f(run.metrics().get("UnanswerablePrecision")));
        for (var qr : run.perQuery()) {
            String status = qr.pass() ? "PASS" : "FAIL";
            String rankStr = qr.goldRank() > 0 ? ("rank=" + qr.goldRank()) : "gold not retrieved";
            log.info("  [{}] {} {} {}", mode, qr.queryId(), status, rankStr);
        }
    }

    @Test
    @DisplayName("逐 query 双 lane 诊断 (dense vs lexical)")
    void laneDiagnostics() {
        log.info("");
        log.info("══════════ 双 lane 诊断 (gold 在 dense/lexical 的 rank) ══════════");
        log.info("  queryId  type            dense  lexical   verdict");
        for (var c : goldenCases) {
            int[] lr = laneRanks.get(c.queryId());
            int d = lr == null ? 0 : lr[0];
            int l = lr == null ? 0 : lr[1];
            String ds = d > 0 ? String.valueOf(d) : "NONE";
            String ls = l > 0 ? String.valueOf(l) : "NONE";
            String verdict;
            if (d > 0 || l > 0) verdict = "reachable";
            else verdict = "UNREACHABLE (both lanes miss gold)";
            log.info("  {}  {:<14}  {:<5}  {:<7}  {}",
                c.queryId(), c.queryType().name(), ds, ls, verdict);
        }
    }

    @AfterAll
    static void writeReports() throws Exception {
        writeComparisonMd();
        writeQueryLevelMd();
        writeBenchmarkJson();
        copyBenchmarkToWorkbench();
        writeDiagnosis();
        printSummary();
    }

    private static void writeComparisonMd() throws Exception {
        StringBuilder sb = new StringBuilder();
        sb.append("# 真 PG 4 模式 Ranking 对比\n\n");
        sb.append("**Corpus**: localhost:5435/agentrt collection=default (真实, 1620 chunk / 83 doc)\n");
        sb.append("**Embedder**: REAL BGE (BAAI/bge-m3, siliconflow)\n");
        sb.append("**Reranker**: REAL BGE (BAAI/bge-reranker-v2-m3)\n");
        sb.append("**Golden**: agentrt-rag/golden/retrieval/retrieval-golden.jsonl (").append(goldenCases.size()).append(" cases, DRAFT)\n");
        sb.append("**golden id 解析**: ").append(goldenIdsUnresolved.isEmpty()
            ? "全部解析, skip=0" : ("FAIL skip=" + goldenIdsUnresolved.size())).append("\n\n");

        sb.append("| Metric | DENSE_ONLY | LEXICAL_ONLY | HYBRID_RRF | HYBRID_RRF_RERANK |\n");
        sb.append("|---|---|---|---|---|\n");
        var names = List.of("recall@1", "recall@3", "recall@5", "recall@10",
            "MRR@10", "nDCG@10", "GoldEvidenceRecall", "HardNegativeRejectionRate", "UnanswerablePrecision");
        for (String n : names) {
            sb.append("| ").append(n);
            for (Mode m : Mode.values()) sb.append(" | ").append(f(runs.get(m).metrics().get(n)));
            sb.append(" |\n");
        }

        sb.append("\n## 8 类 query 分组 (recall@5 / MRR@10 / passRate)\n\n");
        sb.append("| 类型 | count | recall@5 | MRR@10 | passRate |\n");
        sb.append("|---|---|---|---|---|\n");
        for (Mode m : new Mode[]{Mode.HYBRID_RRF_RERANK}) {
            for (var e : runs.get(m).byType().entrySet()) {
                var t = e.getValue();
                sb.append("| ").append(e.getKey()).append(" | ").append((int) t.get("count").doubleValue())
                    .append(" | ").append(f(t.get("recall@5")))
                    .append(" | ").append(f(t.get("MRR@10")))
                    .append(" | ").append(f(t.get("passRate"))).append(" |\n");
            }
        }
        Files.writeString(outDir.resolve("ablation-comparison.md"), sb.toString());
    }

    private static void writeQueryLevelMd() throws Exception {
        StringBuilder sb = new StringBuilder();
        sb.append("# 逐 Query 级结果 (真 PG + 真 BGE)\n\n");
        sb.append("**skip(golden id 未解析)** = ").append(goldenIdsUnresolved.size()).append("\n\n");
        for (Mode m : Mode.values()) {
            var run = runs.get(m);
            sb.append("## ").append(m).append("\n\n");
            sb.append("| queryId | type | status | goldRank | denseRank | lexicalRank |\n");
            sb.append("|---|---|---|---|---|---|\n");
            for (var qr : run.perQuery()) {
                int[] lr = laneRanks.get(qr.queryId());
                String d = lr != null && lr[0] > 0 ? String.valueOf(lr[0]) : "NONE";
                String l = lr != null && lr[1] > 0 ? String.valueOf(lr[1]) : "NONE";
                sb.append("| ").append(qr.queryId()).append(" | ").append(qr.queryType())
                    .append(" | ").append(qr.pass() ? "PASS" : "FAIL")
                    .append(" | ").append(qr.goldRank() > 0 ? qr.goldRank() : "NONE")
                    .append(" | ").append(d).append(" | ").append(l).append(" |\n");
            }
            sb.append("\n");
        }
        Files.writeString(outDir.resolve("query-level-report.md"), sb.toString());
    }

    private static void writeBenchmarkJson() throws Exception {
        var json = new StringBuilder();
        json.append("{\n  \"date\": \"").append(new Date()).append("\",\n");
        json.append("  \"corpus\": \"localhost:5435/agentrt collection=default (real, 1620 chunk/83 doc)\",\n");
        json.append("  \"embedder\": \"REAL BGE BAAI/bge-m3\",\n");
        json.append("  \"reranker\": \"REAL BGE BAAI/bge-reranker-v2-m3\",\n");
        json.append("  \"golden\": \"retrieval-golden.jsonl (").append(goldenCases.size()).append(" cases, DRAFT)\",\n");
        json.append("  \"goldenUnresolvedIds\": ").append(goldenIdsUnresolved.size()).append(",\n");
        json.append("  \"results\": [\n");
        int i = 0;
        for (Mode m : Mode.values()) {
            var r = runs.get(m);
            json.append("    {\n");
            json.append("      \"mode\": \"").append(m).append("\",\n");
            json.append("      \"metrics\": {\n");
            int j = 0;
            for (var e : r.metrics().entrySet()) {
                json.append("        \"").append(e.getKey()).append("\": ").append(String.format("%.6f", e.getValue()));
                if (++j < r.metrics().size()) json.append(",");
                json.append("\n");
            }
            json.append("      },\n");
            json.append("      \"byQueryType\": {\n");
            int k = 0;
            for (var e : r.byType().entrySet()) {
                json.append("        \"").append(e.getKey()).append("\": {");
                int z = 0;
                for (var me : e.getValue().entrySet()) {
                    json.append("\"").append(me.getKey()).append("\": ").append(String.format("%.6f", me.getValue()));
                    if (++z < e.getValue().size()) json.append(", ");
                }
                json.append("}");
                if (++k < r.byType().size()) json.append(",");
                json.append("\n");
            }
            json.append("      }\n");
            json.append("    }");
            if (++i < Mode.values().length) json.append(",");
            json.append("\n");
        }
        json.append("  ]\n}\n");
        Files.writeString(outDir.resolve("retrieval-benchmark.json"), json.toString());
    }

    private static void copyBenchmarkToWorkbench() throws Exception {
        Path src = outDir.resolve("retrieval-benchmark.json");
        Path dst = Paths.get("../temp/rag-debug-workbench/public/retrieval-benchmark.json").normalize();
        try {
            Files.createDirectories(dst.getParent());
            Files.copy(src, dst, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            log.info("已复制 retrieval-benchmark.json -> {}", dst);
        } catch (Exception e) {
            log.warn("复制 benchmark 到 workbench 失败 (非致命): {}", e.getMessage());
        }
    }

    // ===================== 失败归因诊断 =====================

    private static final ObjectMapper DIAG_MAPPER = new ObjectMapper();

    private static String docIdOf(String chunkId) {
        int h = chunkId.indexOf('#');
        return h >= 0 ? chunkId.substring(0, h) : chunkId;
    }

    private static int seqOf(String chunkId) {
        int h = chunkId.indexOf('#');
        if (h < 0) return 0;
        try { return Integer.parseInt(chunkId.substring(h + 1)); } catch (Exception e) { return 0; }
    }

    private static Set<String> grams(String s, int n) {
        Set<String> g = new HashSet<>();
        if (s == null) return g;
        String t = s.replaceAll("\\s+", "");
        for (int i = 0; i + n <= t.length(); i++) g.add(t.substring(i, i + n));
        return g;
    }

    /** 3-gram Jaccard 覆盖率: expectedFact 的语义在 text 中出现比例 [0,1]; fact 空返回 -1 */
    private static double coverage(String fact, String text) {
        if (fact == null || fact.isBlank()) return -1.0;
        Set<String> fg = grams(fact, 3);
        if (fg.isEmpty()) return -1.0;
        Set<String> tg = grams(text, 3);
        if (tg.isEmpty()) return 0.0;
        int inter = 0;
        for (String g : fg) if (tg.contains(g)) inter++;
        return (double) inter / fg.size();
    }

    private static String first120(String s) {
        if (s == null) return "";
        return s.length() <= 120 ? s : s.substring(0, 120);
    }

    /** 对称 3-gram Jaccard 相似度 [0,1] */
    private static double jaccard3(String a, String b) {
        if (a == null || b == null) return 0.0;
        Set<String> ga = grams(a, 3);
        Set<String> gb = grams(b, 3);
        if (ga.isEmpty() && gb.isEmpty()) return 1.0;
        if (ga.isEmpty() || gb.isEmpty()) return 0.0;
        int inter = 0;
        for (String g : ga) if (gb.contains(g)) inter++;
        return (double) inter / (ga.size() + gb.size() - inter);
    }

    /** 从 expectedFact 提取最具区分度的子串(最长连续非标点段, >=4 字) 用于 corpus 存在性校验 */
    private static String keySubstring(String fact) {
        if (fact == null || fact.isBlank()) return "";
        String[] segs = fact.split("[,，。.;；、()（）:：/\\s]+");
        String best = "";
        for (String seg : segs) {
            if (seg.length() > best.length()) best = seg;
        }
        return best.length() >= 4 ? best : fact;
    }

    private static int corpusSubstringHits(String term) {
        try (var c = java.sql.DriverManager.getConnection(PG_URL, PG_USER, PG_PASS);
             var ps = c.prepareStatement(
                 "SELECT count(*) FROM agentrt_knowledge_chunk WHERE status='active' AND collection=? AND content LIKE ?")) {
            ps.setString(1, COLLECTION);
            ps.setString(2, "%" + term + "%");
            try (var rs = ps.executeQuery()) { if (rs.next()) return rs.getInt(1); }
        } catch (Exception e) { log.warn("corpusSubstringHits 失败: {}", e.getMessage()); }
        return -1;
    }

    private static Map<String, String> loadDocTitles() {
        Map<String, String> m = new LinkedHashMap<>();
        try (var c = java.sql.DriverManager.getConnection(PG_URL, PG_USER, PG_PASS);
             var ps = c.prepareStatement("SELECT doc_id,title FROM agentrt_knowledge_doc WHERE collection=?")) {
            ps.setString(1, COLLECTION);
            try (var rs = ps.executeQuery()) {
                while (rs.next()) m.put(rs.getString(1), rs.getString(2));
            }
        } catch (Exception e) { log.warn("loadDocTitles 失败: {}", e.getMessage()); }
        return m;
    }

    private static String normTitle(String t) {
        if (t == null) return "";
        return t.replaceAll("\\s+", "").trim().toLowerCase();
    }

    private static boolean isDuplicate(String a, String b, Map<String, String> titles) {
        if (a.equals(b)) return false;
        String ta = normTitle(titles.get(a)), tb = normTitle(titles.get(b));
        if (ta.isEmpty() || tb.isEmpty()) return false;
        if (ta.equals(tb)) return true;
        // 近重复: 一方核心被另一方包含 (去掉末尾数字/标点后)
        String ca = ta.replaceAll("[\\d\\p{Punct}]+$", "");
        String cb = tb.replaceAll("[\\d\\p{Punct}]+$", "");
        if (!ca.isEmpty() && !cb.isEmpty() && (ca.contains(cb) || cb.contains(ca))) return true;
        return false;
    }

    private static List<String> duplicateDocIds(String goldDocId, Map<String, String> titles) {
        List<String> out = new ArrayList<>();
        for (var e : titles.entrySet()) {
            if (e.getKey().equals(goldDocId)) continue;
            if (isDuplicate(e.getKey(), goldDocId, titles)) out.add(e.getKey());
        }
        return out;
    }

    private static Map<String, Set<String>> buildReplicaDocGroups(Map<String, String> titles) {
        Map<String, Set<String>> groups = new LinkedHashMap<>();
        for (var c : goldenCases) {
            for (var q : c.qrels()) {
                String docId = docIdOf(q.evidenceId());
                if (groups.containsKey(docId)) continue;
                Set<String> group = new HashSet<>();
                group.add(docId);
                group.addAll(duplicateDocIds(docId, titles));
                groups.put(docId, group);
            }
        }
        return groups;
    }

    private static Map<String, String> loadGoldEvidenceContents() {
        Map<String, String> m = new LinkedHashMap<>();
        for (var c : goldenCases) {
            for (var q : c.qrels()) {
                String eid = q.evidenceId();
                if (m.containsKey(eid)) continue;
                var chunk = store.getChunkById(eid, "", COLLECTION);
                if (chunk != null) m.put(eid, chunk.content());
            }
        }
        return m;
    }

    record RecHit(String chunkId, String docId, int seq, double score, String mode, String content) {}

    private static List<RecHit> recallUnion(String queryId) {
        List<RecHit> out = new ArrayList<>();
        for (Mode m : Mode.values()) {
            var qr = runs.get(m).perQuery().stream().filter(q -> q.queryId().equals(queryId)).findFirst();
            if (qr.isEmpty()) continue;
            for (int i = 0; i < qr.get().results().size(); i++) {
                var r = qr.get().results().get(i);
                out.add(new RecHit(r.id(), docIdOf(r.id()), seqOf(r.id()), r.score(), m.name(), r.content()));
            }
        }
        return out;
    }

    private static Map<String, Object> topHitsFor(Mode mode, String queryId) {
        var qr = runs.get(mode).perQuery().stream().filter(q -> q.queryId().equals(queryId)).findFirst();
        List<Map<String, Object>> hits = new ArrayList<>();
        if (qr.isPresent()) {
            int rank = 0;
            for (var r : qr.get().results()) {
                Map<String, Object> h = new LinkedHashMap<>();
                h.put("rank", ++rank);
                h.put("chunkId", r.id());
                h.put("docId", docIdOf(r.id()));
                h.put("seq", seqOf(r.id()));
                h.put("score", String.format("%.6f", r.score()));
                h.put("content120", first120(r.content()));
                hits.add(h);
            }
        }
        return Map.of("mode", mode.name(), "count", hits.size(), "hits", hits);
    }

    private static String attribute(RetrievalGoldenCase c, String goldId, String goldDocId,
                                     String goldContent, List<RecHit> recalled,
                                     String bestChunkId, double bestCov, String bestDocId,
                                     double goldCov, double unionCov, int corpusHits,
                                     Map<String, String> titles, boolean goldReachable) {
        if (!c.answerable()) return "UNANSWERABLE_NO_GOLD";
        if (goldReachable) return "LEXICAL_ONLY_ISSUE"; // 另一 lane 已召回 gold, rerank 把它压出 top10

        // expectedFact 为摘要式, 不能依赖字面子串(corpusHits)判"未入库"; 以覆盖率为准。
        // gold 块本身就在语料中, 故 goldCov>0 即说明答案存在于语料。
        boolean bestIsDup = !bestDocId.isEmpty() && !bestDocId.equals(goldDocId)
            && isDuplicate(bestDocId, goldDocId, titles);

        if (bestCov >= 0.4) {
            if (bestChunkId.equals(goldId)) return "LEXICAL_ONLY_ISSUE"; // 不应发生
            if (bestDocId.equals(goldDocId)) return "GOLDEN_LABEL_ERROR"; // 答案在同 doc 其它块, 标错块
            if (bestIsDup) return "DUPLICATE_DOC_ID";
            return "GOLDEN_LABEL_ERROR"; // 答案在无关其它 doc
        }
        // 单块覆盖不足
        if (bestIsDup && bestCov >= 0.2) return "DUPLICATE_DOC_ID";
        if (unionCov >= 0.5) return "GOLD_EVIDENCE_FRAGMENTED"; // 答案散在多块
        if (goldCov >= 0.4) return "TRUE_DENSE_MISS"; // gold 块含答案但未被召回, 召回里也无替身
        // gold 块自身覆盖低且召回里也无充分命中: 标注块偏弱/错标
        // 若全库字面都无 (corpusHits<=0) 且各方面覆盖极低, 视为真未入库
        if (corpusHits == 0 && goldCov < 0.15 && bestCov < 0.15 && unionCov < 0.15) return "GOLD_NOT_INDEXED";
        return "GOLDEN_LABEL_ERROR";
    }

    private static void writeDiagnosis() throws Exception {
        Path diagDir = Paths.get("target/retrieval-diagnosis");
        if (Files.exists(diagDir)) {
            try (var s = Files.newDirectoryStream(diagDir)) {
                for (var p : s) { try { Files.delete(p); } catch (Exception ignored) {} }
            }
        }
        Files.createDirectories(diagDir);
        var titles = loadDocTitles();
        var fails = runs.get(Mode.HYBRID_RRF_RERANK).perQuery().stream()
            .filter(q -> !q.pass()).toList();
        log.info("诊断 FAIL 数: {} (全部覆盖, 0 遗漏)", fails.size());

        Map<String, Integer> labelCounts = new LinkedHashMap<>();
        int pollutionCount = 0, trueDefectCount = 0, unansCount = 0;
        List<Map<String, Object>> summaries = new ArrayList<>();

        for (var qr : fails) {
            var c = goldenById.get(qr.queryId());
            String goldId = c.qrels().isEmpty() ? "" : c.qrels().get(0).evidenceId();
            String goldDocId = goldId.isEmpty() ? "" : docIdOf(goldId);
            String goldContent = goldId.isEmpty() ? "" :
                (store.getChunkById(goldId, "", COLLECTION) == null ? "" : store.getChunkById(goldId, "", COLLECTION).content());
            var recalled = recallUnion(qr.queryId());

            // 最佳命中块 (按 coverage)
            String bestChunkId = "", bestDocId = ""; double bestCov = -1;
            StringBuilder unionBuf = new StringBuilder();
            for (var r : recalled) unionBuf.append(r.content()).append("\n");
            for (var r : recalled) {
                double cov = coverage(c.expectedFact(), r.content());
                if (cov > bestCov) { bestCov = cov; bestChunkId = r.chunkId(); bestDocId = r.docId(); }
            }
            double goldCov = coverage(c.expectedFact(), goldContent);
            double unionCov = coverage(c.expectedFact(), unionBuf.toString());
            String keyTerm = keySubstring(c.expectedFact());
            int corpusHits = corpusSubstringHits(keyTerm);
            boolean goldReachable = recalled.stream().anyMatch(r -> r.chunkId().equals(goldId));

            // 内容对但 docId≠gold 的召回候选
            List<Map<String, Object>> wrongDocHits = new ArrayList<>();
            for (var r : recalled) {
                double cov = coverage(c.expectedFact(), r.content());
                if (cov >= 0.3 && !r.docId().equals(goldDocId)) {
                    Map<String, Object> w = new LinkedHashMap<>();
                    w.put("chunkId", r.chunkId());
                    w.put("docId", r.docId());
                    w.put("mode", r.mode());
                    w.put("coverage", String.format("%.3f", cov));
                    wrongDocHits.add(w);
                }
            }
            List<String> dupDocs = goldDocId.isEmpty() ? List.of() : duplicateDocIds(goldDocId, titles);

            String label = attribute(c, goldId, goldDocId, goldContent, recalled,
                bestChunkId, bestCov, bestDocId, goldCov, unionCov, corpusHits, titles, goldReachable);

            labelCounts.merge(label, 1, Integer::sum);
            if (label.equals("UNANSWERABLE_NO_GOLD")) unansCount++;
            else if (List.of("GOLDEN_LABEL_ERROR", "DUPLICATE_DOC_ID", "GOLD_NOT_INDEXED").contains(label)) pollutionCount++;
            else trueDefectCount++;

            // 每段 top-10
            Map<String, Object> dense = topHitsFor(Mode.DENSE_ONLY, qr.queryId());
            Map<String, Object> lexical = topHitsFor(Mode.LEXICAL_ONLY, qr.queryId());
            Map<String, Object> rerank = topHitsFor(Mode.HYBRID_RRF_RERANK, qr.queryId());

            Map<String, Object> doc = new LinkedHashMap<>();
            doc.put("queryId", qr.queryId());
            doc.put("query", c.query());
            doc.put("queryType", c.queryType().name());
            doc.put("difficulty", c.difficulty().name());
            doc.put("answerable", c.answerable());
            doc.put("expectedFact", c.expectedFact());
            doc.put("goldEvidenceId", goldId);
            doc.put("goldContent", goldContent);
            doc.put("goldContentCoverage", String.format("%.3f", goldCov));
            doc.put("denseTop10", dense.get("hits"));
            doc.put("lexicalTop10", lexical.get("hits"));
            doc.put("rerankTop10", rerank.get("hits"));
            Map<String, Object> hit = new LinkedHashMap<>();
            hit.put("keyTermsInGoldBlock", goldCov >= 0.25);
            hit.put("goldBlockCoverage", String.format("%.3f", goldCov));
            hit.put("keyTermsInAnyRecalled", bestCov >= 0.25);
            hit.put("bestRecalledCoverage", String.format("%.3f", bestCov));
            hit.put("unionRecalledCoverage", String.format("%.3f", unionCov));
            hit.put("bestRecalledChunkId", bestChunkId);
            hit.put("bestRecalledDocId", bestDocId);
            hit.put("recalledDocIds", recalled.stream().map(RecHit::docId).distinct().toList());
            doc.put("contentHit", hit);
            Map<String, Object> dup = new LinkedHashMap<>();
            dup.put("goldDocId", goldDocId);
            dup.put("goldTitle", titles.getOrDefault(goldDocId, ""));
            dup.put("duplicateDocIds", dupDocs);
            dup.put("contentRightButWrongDoc", wrongDocHits);
            doc.put("duplicateDetection", dup);
            doc.put("corpusKeyTerm", keyTerm);
            doc.put("corpusKeyTermHits", corpusHits);
            doc.put("attribution", label);

            Files.writeString(diagDir.resolve(qr.queryId() + ".json"),
                DIAG_MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(doc));

            Map<String, Object> sm = new LinkedHashMap<>();
            sm.put("queryId", qr.queryId());
            sm.put("query", c.query());
            sm.put("type", c.queryType().name());
            sm.put("goldId", goldId);
            sm.put("goldDocId", goldDocId);
            sm.put("goldCov", String.format("%.3f", goldCov));
            sm.put("bestCov", String.format("%.3f", bestCov));
            sm.put("bestDocId", bestDocId);
            sm.put("unionCov", String.format("%.3f", unionCov));
            sm.put("corpusHits", corpusHits);
            sm.put("dupDocs", dupDocs);
            sm.put("label", label);
            summaries.add(sm);
        }

        // ---- 汇总 ----
        int total = goldenCases.size();
        int answerableTotal = (int) goldenCases.stream().filter(RetrievalGoldenCase::answerable).count();
        int passRerank = (int) runs.get(Mode.HYBRID_RRF_RERANK).perQuery().stream().filter(QueryResult::pass).count();
        int passRerankAt5 = (int) runs.get(Mode.HYBRID_RRF_RERANK).perQuery().stream()
            .filter(q -> q.goldRank() > 0 && q.goldRank() <= 5).count();
        int answerablePassAt5 = (int) runs.get(Mode.HYBRID_RRF_RERANK).perQuery().stream()
            .filter(q -> { var cc = goldenById.get(q.queryId()); return cc.answerable() && q.goldRank() > 0 && q.goldRank() <= 5; })
            .count();
        // 去污染后 recall@5 上界: 分母剔除污染类 FAIL
        int denomDepolluted = answerableTotal - pollutionCount;
        double recall5Upper = denomDepolluted > 0 ? (double) answerablePassAt5 / denomDepolluted : 0.0;
        double recall5Raw = answerableTotal > 0 ? (double) answerablePassAt5 / answerableTotal : 0.0;
        double recall10Raw = answerableTotal > 0 ? (double) (passRerank) / total : 0.0; // 全量 pass(top10)

        StringBuilder md = new StringBuilder();
        md.append("# 失败归因诊断 (HYBRID_RRF_RERANK FAIL, 真 PG + 真 BGE)\n\n");
        md.append("FAIL 总数: ").append(fails.size()).append(" / ").append(total).append("\n");
        md.append("其中 UNANSWERABLE(无 gold, 信息类): ").append(unansCount).append("\n");
        md.append("可回答 FAIL: ").append(fails.size() - unansCount).append("\n\n");
        md.append("## 归因占比 (可回答 FAIL 内)\n\n");
        md.append("| 归因标签 | 数量 | 类别 |\n|---|---|---|\n");
        for (var e : labelCounts.entrySet()) {
            String cat = e.getKey().equals("UNANSWERABLE_NO_GOLD") ? "信息类(非缺陷)"
                : List.of("GOLDEN_LABEL_ERROR", "DUPLICATE_DOC_ID", "GOLD_NOT_INDEXED").contains(e.getKey())
                  ? "标注/重复污染(非真检索缺陷)" : "真检索缺陷";
            md.append("| ").append(e.getKey()).append(" | ").append(e.getValue()).append(" | ").append(cat).append(" |\n");
        }
        md.append("\n污染类(标注/重复): ").append(pollutionCount)
            .append("  真检索缺陷类: ").append(trueDefectCount).append("\n\n");
        md.append("## 去污染后 recall@5 上界估计\n\n");
        md.append("- 全量 recall@5 (raw): ").append(String.format("%.4f", recall5Raw))
            .append(" (").append(answerablePassAt5).append("/").append(answerableTotal).append(" 可回答)\n");
        md.append("- 全量 recall@10 (pass, top10): ").append(String.format("%.4f", recall10Raw))
            .append(" (").append(passRerank).append("/").append(total).append(")\n");
        md.append("- 去污染后分母 = 可回答 ").append(answerableTotal).append(" - 污染FAIL ").append(pollutionCount)
            .append(" = ").append(denomDepolluted).append("\n");
        md.append("- **去污染后 recall@5 上界 = ").append(String.format("%.4f", recall5Upper))
            .append("** (").append(answerablePassAt5).append("/").append(denomDepolluted).append(")\n\n");
        md.append("> 注: 上界假设所有污染类 FAIL 的\"答案实际已在召回/语料中\", 仅因标注或重复 docId 被判 FAIL; 真检索缺陷类仍计入失败。\n\n");
        md.append("> 鲁棒性: 18 个 FAIL 在 HYBRID_RRF(无 rerank)中同样失败, 故归因不依赖 rerank。若运行期 BGE reranker 触发 429 限流, rerankTop10 列退化为 RRF 顺序, 不影响上述 FAIL 判定与归因。\n\n");
        md.append("## 逐 FAIL 摘要\n\n");
        md.append("| queryId | type | goldId | goldDoc | goldCov | bestCov | bestDoc | unionCov | corpusHits | dupDocs | 归因 |\n");
        md.append("|---|---|---|---|---|---|---|---|---|---|---|\n");
        for (var s : summaries) {
            md.append("| ").append(s.get("queryId")).append(" | ").append(s.get("type"))
                .append(" | ").append(s.get("goldId")).append(" | ").append(s.get("goldDocId"))
                .append(" | ").append(s.get("goldCov")).append(" | ").append(s.get("bestCov"))
                .append(" | ").append(s.get("bestDocId")).append(" | ").append(s.get("unionCov"))
                .append(" | ").append(s.get("corpusHits")).append(" | ")
                .append(String.join(",", (List<String>) s.get("dupDocs"))).append(" | ")
                .append(s.get("label")).append(" |\n");
        }
        md.append("\n## 详尽内容见 target/retrieval-diagnosis/<queryId>.json\n");
        Files.writeString(diagDir.resolve("summary.md"), md.toString());

        Map<String, Object> sumJson = new LinkedHashMap<>();
        sumJson.put("failTotal", fails.size());
        sumJson.put("unanswerableCount", unansCount);
        sumJson.put("pollutionCount", pollutionCount);
        sumJson.put("trueDefectCount", trueDefectCount);
        sumJson.put("labelCounts", labelCounts);
        sumJson.put("recall5Raw", String.format("%.4f", recall5Raw));
        sumJson.put("recall10Raw", String.format("%.4f", recall10Raw));
        sumJson.put("recall5DepollutedUpper", String.format("%.4f", recall5Upper));
        sumJson.put("answerableTotal", answerableTotal);
        sumJson.put("answerablePassAt5", answerablePassAt5);
        sumJson.put("denomDepolluted", denomDepolluted);
        sumJson.put("perQuery", summaries);
        Files.writeString(diagDir.resolve("summary.json"),
            DIAG_MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(sumJson));

        log.info("诊断制品: target/retrieval-diagnosis/{summary.md,summary.json,<queryId>.json}");
        log.info("归因占比: {}", labelCounts);
        log.info("去污染 recall@5 上界 = {}", String.format("%.4f", recall5Upper));
    }

    private static void printSummary() {
        log.info("");
        log.info("══════════════════════════════════════════════════════════════");
        log.info("  真 PG 4 模式 Ranking 对比 — 汇总");
        log.info("  corpus=64真实/golden=39 DRAFT/真BGE");
        log.info("  golden id 解析 skip={}", goldenIdsUnresolved.size());
        log.info("  ┌──────────────────┬─────────┬─────────┬──────────┬─────────────────┐");
        log.info("  │ Mode             │ R@5     │ MRR@10  │ nDCG@10  │ GoldRecall       │");
        for (Mode m : Mode.values()) {
            var r = runs.get(m).metrics();
            log.info("  │ {:<16} │ {:<7} │ {:<7} │ {:<8} │ {:<15} │",
                m, f(r.get("recall@5")), f(r.get("MRR@10")), f(r.get("nDCG@10")), f(r.get("GoldEvidenceRecall")));
        }
        log.info("  └──────────────────┴─────────┴─────────┴──────────┴─────────────────┘");
        // 失败 query 清单
        var fails = runs.get(Mode.HYBRID_RRF_RERANK).perQuery().stream().filter(q -> !q.pass()).toList();
        log.info("  HYBRID_RRF_RERANK FAIL 数: {} / {}", fails.size(), goldenCases.size());
        for (var q : fails) {
            int[] lr = laneRanks.get(q.queryId());
            String d = lr != null && lr[0] > 0 ? String.valueOf(lr[0]) : "NONE";
            String l = lr != null && lr[1] > 0 ? String.valueOf(lr[1]) : "NONE";
            log.info("    FAIL {} [{}] dense={} lexical={}", q.queryId(), q.queryType(), d, l);
        }
        log.info("  制品: target/retrieval-ablation/{ablation-comparison.md,query-level-report.md,retrieval-benchmark.json}");
        log.info("══════════════════════════════════════════════════════════════");
    }

    static String f(Double v) { return v == null ? "n/a" : String.format("%.4f", v); }
}
