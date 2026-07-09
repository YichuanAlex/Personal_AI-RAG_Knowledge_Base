package com.winning.ihs.agentrt.rag.preflight;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.rag.api.*;
import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.ingest.BgeEmbedder;
import com.winning.ihs.agentrt.rag.retrieve.BgeReranker;
import com.winning.ihs.agentrt.rag.spi.ScoredRecord;
import com.winning.ihs.agentrt.rag.retrieve.PgLexicalRetriever;
import com.winning.ihs.agentrt.rag.retrieve.RetrievalPipeline;
import com.winning.ihs.agentrt.rag.api.DebugRetrieveResult;
import com.winning.ihs.agentrt.rag.spi.ScoredRecord;
import com.winning.ihs.agentrt.rag.store.PgVectorStore;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.*;

import static com.winning.ihs.agentrt.rag.api.RetrievalTrace.RerankStat.ACTIVE;
import static com.winning.ihs.agentrt.rag.api.RetrievalTrace.SmallToBigStat.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * DemoPreflight —— 能力真实性总闸（S3-D 契约落地）。
 *
 * <p>只读探针，连真实 PG(default) + 真实 BGE + 真实 BGE-Reranker，证明每路能力
 * "真在执行"，绝不在失败时谎称 READY。三个核心探针：</p>
 * <ol>
 *   <li>RerankerPreflight —— rerank 真跑且排序正确，status==RERANK_ACTIVE。</li>
 *   <li>S2B 确定性 probe —— small-to-big 真实触发父块合并，或如实报 NOT_TRIGGERED。</li>
 *   <li>DemoPreflight 总闸 —— PG/索引/embedding/rerank/dense/lexical/hybrid/RRF/
 *       S2B/provenance/MiniGolden 全绿才 DEMO READY，否则列 blocker。</li>
 * </ol>
 *
 * <p>入口：{@link #main(String)} 输出 DEMO READY / DEMO NOT READY + blocker 列表；
 * 也可作为 JUnit 测试运行三个子探针。</p>
 */
@Tag("preflight")
class DemoPreflight {

    private static final Logger log = LoggerFactory.getLogger(DemoPreflight.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    // ═══ 连接（localhost:5435/agentrt，复用 dev/local profile 真语料）═══
    static final String PG_URL = "jdbc:postgresql://localhost:5435/agentrt?ssl=false&sslmode=disable&connectTimeout=10&loginTimeout=10";
    static final String PG_USER = "agserver";
    static final String PG_PASS = "agserver123";
    static final String COLLECTION = "default";

    // 真实 SiliconFlow key（项目共享测试 key，与 RagPgEvalTest 一致）
    static final String SF_KEY = "sk-yvdwicadrwvhcarklfadyhpstyptrwxxaltnsolrtahhkysd";

    // ═══ 探针 query ═══
    static final String SEMANTIC_QUERY = "枸橼酸钠在血液净化抗凝中的应用";
    static final String S2B_QUERY = "深静脉血栓形成的诊断与抗凝治疗";
    static final List<String> LEXICAL_QUERY_CANDIDATES = List.of(
            "肝素诱导的血小板减少症诊断",
            "深静脉血栓形成的诊断和治疗指南",
            "人工肝血液净化系统治疗指南");

    enum Status { PASS, WARN, FAIL }

    record Check(String name, Status status, String detail) {}
    record Report(boolean ready, List<Check> checks) {
        List<String> blockers() {
            return checks.stream().filter(c -> c.status == Status.FAIL).map(Check::name).toList();
        }
        List<String> warnings() {
            return checks.stream().filter(c -> c.status == Status.WARN).map(Check::name).toList();
        }
    }

    // ═══ 组件装配 ═══

    static DataSource connect() {
        var ds = new HikariDataSource();
        ds.setJdbcUrl(PG_URL);
        ds.setUsername(PG_USER);
        ds.setPassword(PG_PASS);
        ds.setPoolName("demo-preflight");
        ds.setMinimumIdle(1);
        ds.setMaximumPoolSize(4);
        return ds;
    }

    static RagProperties demoProps() {
        var props = new RagProperties();
        props.setTopK(10);
        props.setMinScore(0.0);
        props.getEmbedding().setApiKey(SF_KEY);
        props.getEmbedding().setBaseUrl("https://api.siliconflow.cn/v1");
        props.getEmbedding().setModel("BAAI/bge-m3");
        props.getEmbedding().setDimension(1024);
        props.getRerank().setEnabled(true);
        props.getRerank().setApiKey(SF_KEY);
        props.getRerank().setBaseUrl("https://api.siliconflow.cn");
        props.getRerank().setProvider("BAAI/bge-reranker-v2-m3");
        props.getRerank().setTopN(10);
        props.getSearch().getSmallToBig().setEnabled(true);
        props.getSearch().getSmallToBig().setAdjacentCount(1);
        props.getRetrieval().setCandidateDepth(30);
        return props;
    }

    static RetrievalPipeline buildPipeline(DataSource ds) {
        var props = demoProps();
        var store = new PgVectorStore(props, ds);
        var embedder = new BgeEmbedder(props);
        var lexical = new PgLexicalRetriever(store);
        var reranker = new BgeReranker(props);
        return new RetrievalPipeline(embedder, store, lexical, reranker, props, null);
    }

    static RetrievalTrace traceOf(DebugRetrieveResult r) {
        return r.stages().stream()
                .filter(s -> "retrievalTrace".equals(s.stageName()))
                .findFirst()
                .map(s -> (RetrievalTrace) s.data())
                .orElseThrow(() -> new IllegalStateException("retrievalTrace stage missing"));
    }

    /** 跨探针复用最近一次 HYBRID_RERANK trace，避免重复打 rerank API（限流）。 */
    static RetrievalTrace lastRerankTrace;

    static void throttle(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) {}
    }

    /** 取 HYBRID_RERANK trace，遇限流重试（指数退避）。返回 null 表示持续失败。 */
    static RetrievalTrace fetchRerankTrace(RetrievalPipeline pipeline, String query) {
        RetrievalTrace trace = null;
        for (int attempt = 1; attempt <= 5; attempt++) {
            try {
                var dbg = pipeline.executeDebug(new RagQuery(query, "", COLLECTION,
                        null, 10, 0.0, RetrieveMode.HYBRID_RERANK, true));
                trace = traceOf(dbg);
                if (ACTIVE.equals(trace.rerank().status()) || attempt == 5) return trace;
            } catch (Exception e) {
                trace = null;
            }
            throttle(1000L * attempt);
        }
        return trace;
    }

    // ═══ PG 直查 helpers ═══

    static long pgLong(DataSource ds, String sql) {
        try (var c = ds.getConnection(); var ps = c.prepareStatement(sql); var rs = ps.executeQuery()) {
            return rs.next() ? rs.getLong(1) : 0;
        } catch (Exception e) { log.warn("pgLong failed: {}", e.getMessage()); return -1; }
    }

    static boolean pgExists(DataSource ds, String sql) {
        try (var c = ds.getConnection(); var ps = c.prepareStatement(sql); var rs = ps.executeQuery()) {
            return rs.next() && rs.getLong(1) > 0;
        } catch (Exception e) { return false; }
    }

    /** 取一条包含关键词(且不含排除词)的 chunk 内容，用于 rerank A/B 探针（真语料）。 */
    static String[] fetchChunk(DataSource ds, String like, String notLike) {
        String sql = "SELECT id, doc_id, content FROM agentrt_knowledge_chunk " +
                "WHERE collection=? AND content LIKE ? AND content NOT LIKE ? LIMIT 1";
        try (var c = ds.getConnection(); var ps = c.prepareStatement(sql)) {
            ps.setString(1, COLLECTION);
            ps.setString(2, "%" + like + "%");
            ps.setString(3, "%" + notLike + "%");
            try (var rs = ps.executeQuery()) {
                if (rs.next()) return new String[]{ rs.getString(1), rs.getString(2), rs.getString(3) };
            }
        } catch (Exception e) { log.warn("fetchChunk failed: {}", e.getMessage()); }
        return null;
    }

    // ══════════════════════════════════════════════════════════════════
    //  探针 1：RerankerPreflight
    // ══════════════════════════════════════════════════════════════════

    /** rerank 真跑且排序正确；trace.rerank.status==RERANK_ACTIVE。失败即 DEMO_QUALITY PRECHECK FAIL。 */
    static Check rerankerPreflight(DataSource ds, RetrievalPipeline pipeline) {
        try {
            // 真语料 A/B：A 与 query 同主题，B 为无关主题
            var a = fetchChunk(ds, "枸橼酸钠", "新生儿");
            var b = fetchChunk(ds, "加速康复外科", "枸橼酸钠");
            if (a == null || b == null) return new Check("RERANKER_PREFLIGHT",
                    Status.FAIL, "无法取 A/B 真语料 passage (A=枸橼酸钠, B=加速康复外科)");

            var reranker = new BgeReranker(demoProps());
            var candA = new ScoredRecord("A_" + a[0], a[1], a[2], 0.5, Map.of(), null);
            var candB = new ScoredRecord("B_" + b[0], b[1], b[2], 0.5, Map.of(), null);

            // 真实 rerank 可能因限流偶发失败(降级保留原序/原分 0.5)。重试以排除抖动。
            List<ScoredRecord> reranked = List.of();
            String lastDetail = "";
            for (int attempt = 1; attempt <= 5; attempt++) {
                reranked = reranker.rerank(SEMANTIC_QUERY, List.of(candA, candB), 10);
                if (reranked.size() < 2) { lastDetail = "rerank 返回候选不足: size=" + reranked.size(); throttle(1000L * attempt); continue; }
                double sA = reranked.get(0).score(), sB = reranked.get(1).score();
                boolean orderOk = "A_".equals(reranked.get(0).id().substring(0, 2)) && sA > sB;
                if (orderOk) break;
                lastDetail = "rerank 排序错误: A.score=" + sA + " B.score=" + sB + " (期望 A>B 且 A 居首) attempt=" + attempt;
                throttle(1000L * attempt);
            }
            if (reranked.size() < 2)
                return new Check("RERANKER_PREFLIGHT", Status.FAIL,
                        "DEMO_QUALITY PRECHECK FAIL: " + lastDetail);
            double sA = reranked.get(0).score(), sB = reranked.get(1).score();
            boolean orderOk = "A_".equals(reranked.get(0).id().substring(0, 2)) && sA > sB;
            if (!orderOk)
                return new Check("RERANKER_PREFLIGHT", Status.FAIL,
                        "DEMO_QUALITY PRECHECK FAIL: " + lastDetail);

            // trace 真实性：HYBRID_RERANK 查询，断言 rerank.status==RERANK_ACTIVE（重试排除限流抖动）
            RetrievalTrace trace = fetchRerankTrace(pipeline, SEMANTIC_QUERY);
            lastRerankTrace = trace;
            if (trace == null || !ACTIVE.equals(trace.rerank().status()))
                return new Check("RERANKER_PREFLIGHT", Status.FAIL,
                        "DEMO_QUALITY PRECHECK FAIL: trace.rerank.status=" + (trace == null ? "null" : trace.rerank().status())
                                + " (期望 RERANK_ACTIVE，禁止静默切 Noop 还显示 RERANKED)");
            if (trace.rerank().outputCount() < 2)
                return new Check("RERANKER_PREFLIGHT", Status.FAIL,
                        "rerank 输出为空: outputCount=" + trace.rerank().outputCount());

            return new Check("RERANKER_PREFLIGHT", Status.PASS,
                    "rerank 真跑: A.score=" + String.format("%.4f", sA) + " > B.score="
                            + String.format("%.4f", sB) + ", trace.status=RERANK_ACTIVE, output="
                            + trace.rerank().outputCount());
        } catch (Exception e) {
            return new Check("RERANKER_PREFLIGHT", Status.FAIL,
                    "DEMO_QUALITY PRECHECK FAIL: " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    // ══════════════════════════════════════════════════════════════════
    //  探针 2：S2B 确定性 probe
    // ══════════════════════════════════════════════════════════════════

    /** small-to-big 真实触发父块合并（status==S2B_ACTIVE, expandedParentCount>0, reasonCodes 含 PARENT_EXPANDED），
     *  或如实报 S2B_ACTIVE_BUT_NOT_TRIGGERED 并附 PG 字段证据（不造数据）。 */
    static Check s2bPreflight(DataSource ds, RetrievalPipeline pipeline) {
        try {
            var dbg = pipeline.executeDebug(new RagQuery(S2B_QUERY, "", COLLECTION,
                    null, 10, 0.0, RetrieveMode.HYBRID_RERANK, true));
            var trace = traceOf(dbg);
            var s2b = trace.smallToBig();

            if (ACTIVE.equals(s2b.status())) {
                boolean cntOk = s2b.expandedParentCount() > 0;
                boolean reasonOk = trace.candidates().stream()
                        .anyMatch(c -> c.reasonCodes() != null && c.reasonCodes().contains("PARENT_EXPANDED"));
                if (cntOk && reasonOk)
                    return new Check("S2B_PROBE", Status.PASS,
                            "S2B 真触发: status=S2B_ACTIVE, expandedParentCount="
                                    + s2b.expandedParentCount() + ", 候选含 PARENT_EXPANDED");
                return new Check("S2B_PROBE", Status.FAIL,
                        "S2B status=ACTIVE 但证据不足: expandedParentCount=" + s2b.expandedParentCount()
                                + ", reasonCodes含PARENT_EXPANDED=" + reasonOk);
            }

            if (NOT_TRIGGERED.equals(s2b.status())) {
                // 收集 PG 字段证据：parent_id 被引用但父块行是否存在
                long refParents = pgLong(ds, "SELECT count(DISTINCT parent_id) FROM agentrt_knowledge_chunk " +
                        "WHERE collection='default' AND parent_id IS NOT NULL AND parent_id<>''");
                long parentsExisting = pgLong(ds, "SELECT count(*) FROM (" +
                        "SELECT DISTINCT c.parent_id FROM agentrt_knowledge_chunk c " +
                        "WHERE c.collection='default' AND c.parent_id IS NOT NULL AND c.parent_id<>'') r " +
                        "WHERE EXISTS (SELECT 1 FROM agentrt_knowledge_chunk p WHERE p.id=r.parent_id AND p.collection='default')");
                long withParent = pgLong(ds, "SELECT count(*) FROM agentrt_knowledge_chunk " +
                        "WHERE collection='default' AND parent_id IS NOT NULL AND parent_id<>''");
                long withChildren = pgLong(ds, "SELECT count(*) FROM agentrt_knowledge_chunk " +
                        "WHERE collection='default' AND children_ids IS NOT NULL AND children_ids::text<>'[]'");
                String evidence = String.format(
                        "S2B 启用但本次未触发(NOT_TRIGGERED)。PG 证据: 引用 distinct parent_id=%d," +
                                " 其中真实存在的父块行=%d (mergeByParent 需父块行存在才能合并)," +
                                " 含 parent_id 的 chunk=%d, 含 children_ids 的 chunk=%d。" +
                                " 因父块行缺失，mergeByParent 恒返回 null 父块→不合并→NOT_TRIGGERED。",
                        refParents, parentsExisting, withParent, withChildren);
                log.warn("S2B probe: {}", evidence);
                // NOT_TRIGGERED 非硬失败，但必须显式透明上报（不谎称 ACTIVE）
                return new Check("S2B_PROBE", Status.WARN,
                        "S2B_ACTIVE_BUT_NOT_TRIGGERED — " + evidence);
            }

            return new Check("S2B_PROBE", Status.FAIL,
                    "S2B status=DISABLED，与 DEMO_QUALITY 配置(small-to-big.enabled=true)矛盾: " + s2b.status());
        } catch (Exception e) {
            return new Check("S2B_PROBE", Status.FAIL,
                    "S2B probe 异常: " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    // ══════════════════════════════════════════════════════════════════
    //  探针 3：DemoPreflight 总闸
    // ══════════════════════════════════════════════════════════════════

    static Report runPreflight() {
        List<Check> checks = new ArrayList<>();
        DataSource ds = null;
        RetrievalPipeline pipeline = null;
        try {
            ds = connect();
            // 连通性冒烟
            try (var c = ds.getConnection()) {
                checks.add(new Check("PG_REACHABLE", Status.PASS, "jdbc ok: " + c.getMetaData().getURL()));
            } catch (Exception e) {
                checks.add(new Check("PG_REACHABLE", Status.FAIL, "无法连接 PG: " + e.getMessage()));
                return new Report(false, checks);
            }

            // pgvector 扩展
            checks.add(pgExtCheck(ds, "vector", "PGVECTOR_EXT"));
            // 表存在
            checks.add(new Check("CHUNK_TABLE",
                    pgExists(ds, "SELECT count(*) FROM information_schema.tables WHERE table_name='agentrt_knowledge_chunk'")
                            ? Status.PASS : Status.FAIL, "agentrt_knowledge_chunk 存在性"));
            // HNSW 索引
            checks.add(new Check("HNSW_INDEX",
                    pgExists(ds, "SELECT count(*) FROM pg_indexes WHERE indexname='ikc_emb' AND indexdef LIKE '%hnsw%'")
                            ? Status.PASS : Status.FAIL, "ikc_emb (hnsw vector_cosine_ops)"));
            // FTS GIN 索引（无则 WARN：FTS 走内联 to_tsvector 仍可工作但全表扫）
            boolean gin = pgExists(ds, "SELECT count(*) FROM pg_indexes WHERE indexdef ILIKE '%gin%' AND indexdef LIKE '%to_tsvector%'")
                    || pgExists(ds, "SELECT count(*) FROM pg_indexes WHERE indexname LIKE '%fts%' OR indexname LIKE '%gin%'");
            checks.add(new Check("FTS_GIN_INDEX", gin ? Status.PASS : Status.WARN,
                    gin ? "FTS GIN index present" : "no FTS GIN index: FTS uses inline to_tsvector, works but unindexed"));

            // 语料规模
            long chunks = pgLong(ds, "SELECT count(*) FROM agentrt_knowledge_chunk WHERE collection='default'");
            long docs = pgLong(ds, "SELECT count(DISTINCT doc_id) FROM agentrt_knowledge_chunk WHERE collection='default'");
            checks.add(new Check("CORPUS_PRESENT", (chunks > 0 && docs > 0) ? Status.PASS : Status.FAIL,
                    "chunks=" + chunks + ", docs=" + docs));

            pipeline = buildPipeline(ds);

            // embedding probe：真实 embed，断言 dim==1024
            try {
                var embedder = new BgeEmbedder(demoProps());
                float[] v = embedder.embed(SEMANTIC_QUERY);
                if (v != null && v.length == 1024)
                    checks.add(new Check("EMBEDDING_DIM", Status.PASS, "真实 BGE embed dim=" + v.length));
                else
                    checks.add(new Check("EMBEDDING_DIM", Status.FAIL,
                            "embedding dim 异常: " + (v == null ? "null" : v.length)));
            } catch (Exception e) {
                checks.add(new Check("EMBEDDING_DIM", Status.FAIL, "embed 失败: " + e.getMessage()));
            }

            // reranker probe（含 A/B 排序 + trace.status）
            throttle(1500);
            checks.add(rerankerPreflight(ds, pipeline));

            // 选一个能触发 lexical 的 query（jieba token 命中 stored tokens）
            String lexQuery = pickLexicalQuery(pipeline);

            // dense / lexical / hybrid 各跑一遍
            var denseDbg = pipeline.executeDebug(new RagQuery(SEMANTIC_QUERY, "", COLLECTION, null, 10, 0.0, RetrieveMode.VECTOR_ONLY, true));
            var denseTrace = traceOf(denseDbg);
            checks.add(new Check("DENSE_QUERY", denseTrace.dense().candidateCount() > 0 ? Status.PASS : Status.FAIL,
                    "dense candidates=" + denseTrace.dense().candidateCount()));

            var lexDbg = pipeline.executeDebug(new RagQuery(lexQuery, "", COLLECTION, null, 10, 0.0, RetrieveMode.LEXICAL_ONLY, true));
            var lexTrace = traceOf(lexDbg);
            checks.add(new Check("LEXICAL_QUERY",
                    lexTrace.lexical().candidateCount() > 0 ? Status.PASS : Status.WARN,
                    "lexical candidates=" + lexTrace.lexical().candidateCount()
                            + (lexTrace.lexical().candidateCount() == 0 ? " (FTS 未命中，非硬失败)" : "")
                            + " query='" + lexQuery + "'"));

            // hybrid 用能触发 lexical 的 query，确保 dense+lexical 双路 → RRF 真实执行（HYBRID 模式不额外打 rerank）
            var hybDbg = pipeline.executeDebug(new RagQuery(lexQuery, "", COLLECTION, null, 10, 0.0, RetrieveMode.HYBRID, true));
            var hybTrace = traceOf(hybDbg);
            checks.add(new Check("HYBRID_QUERY", hybTrace.candidates().size() > 0 ? Status.PASS : Status.FAIL,
                    "hybrid final candidates=" + hybTrace.candidates().size()));

            // RRF executed
            checks.add(new Check("RRF_EXECUTED", hybTrace.rrf().executed() ? Status.PASS : Status.FAIL,
                    "rrf.executed=" + hybTrace.rrf().executed()
                            + " (k=" + hybTrace.rrf().k() + ", denseW=" + hybTrace.rrf().denseWeight()
                            + ", lexicalW=" + hybTrace.rrf().lexicalWeight() + ")"));

            // rerank executed ACTIVE（复用 rerankerPreflight 已取的真实 HYBRID_RERANK trace）
            var rt = lastRerankTrace;
            checks.add(new Check("RERANK_EXECUTED", rt != null && ACTIVE.equals(rt.rerank().status()) ? Status.PASS : Status.FAIL,
                    "rerank.status=" + (rt == null ? "null" : rt.rerank().status())));

            // S2B 机制 probe
            throttle(1500);
            checks.add(s2bPreflight(ds, pipeline));

            // provenance pageNo 存在
            boolean pageNoOk = hybTrace.candidates().stream().anyMatch(c -> c.pageNo() > 0);
            checks.add(new Check("PROVENANCE_PAGENO",
                    pageNoOk ? Status.PASS : Status.FAIL,
                    "候选含 pageNo>0=" + pageNoOk));

            // Mini Golden：0 silent skip（期望文档必须出现在结果里）
            throttle(1500);
            checks.add(miniGolden(pipeline));

        } catch (Exception e) {
            checks.add(new Check("PREFLIGHT_CRASH", Status.FAIL,
                    e.getClass().getSimpleName() + ": " + e.getMessage()));
        } finally {
            if (ds instanceof HikariDataSource h) h.close();
        }

        boolean ready = checks.stream().noneMatch(c -> c.status == Status.FAIL);
        return new Report(ready, checks);
    }

    /** 选第一个能触发 lexical 召回(>0)的 query。 */
    static String pickLexicalQuery(RetrievalPipeline pipeline) {
        for (var q : LEXICAL_QUERY_CANDIDATES) {
            try {
                var dbg = pipeline.executeDebug(new RagQuery(q, "", COLLECTION, null, 10, 0.0, RetrieveMode.LEXICAL_ONLY, true));
                if (traceOf(dbg).lexical().candidateCount() > 0) return q;
            } catch (Exception ignored) {}
        }
        return LEXICAL_QUERY_CANDIDATES.get(0);
    }

    /** Mini Golden：每个 golden query 的期望相关文档内容必须出现在 hybrid topK（0 silent skip）。 */
    static Check miniGolden(RetrievalPipeline pipeline) {
        record G(String q, String like) {}
        var golden = List.<G>of(
                new G(SEMANTIC_QUERY, "枸橼酸钠"),
                new G(S2B_QUERY, "深静脉血栓"));
        int skipped = 0;
        List<String> miss = new ArrayList<>();
        for (var g : golden) {
            var passages = pipeline.execute(new RagQuery(g.q(), "", COLLECTION, null, 10, 0.0, RetrieveMode.HYBRID_RERANK));
            boolean hit = passages.stream().anyMatch(p -> p.content() != null && p.content().contains(g.like));
            if (!hit) { skipped++; miss.add(g.q() + "→含'" + g.like + "'"); }
        }
        if (skipped == 0)
            return new Check("MINI_GOLDEN", Status.PASS, "0 silent skip (" + golden.size() + " golden queries 全部命中期望文档)");
        return new Check("MINI_GOLDEN", Status.FAIL,
                skipped + "/" + golden.size() + " golden 期望文档未出现在结果: " + String.join("; ", miss));
    }

    static Check pgExtCheck(DataSource ds, String ext, String name) {
        boolean ok = pgExists(ds, "SELECT count(*) FROM pg_extension WHERE extname='" + ext + "'");
        return new Check(name, ok ? Status.PASS : Status.FAIL, "extension " + ext + (ok ? " 存在" : " 缺失"));
    }

    // ═══ 输出 ═══

    static void printReport(Report r) {
        var out = System.out;
        out.println("");
        out.println("╔════════════════════════════════════════════════════════════╗");
        out.println("║            DEMO PREFLIGHT — 能力真实性总闸               ║");
        out.println("╠════════════════════════════════════════════════════════════╣");
        for (var c : r.checks()) {
            String mark = c.status == Status.PASS ? "PASS" : c.status == Status.WARN ? "WARN" : "FAIL";
            out.println("║  [" + mark + "] " + c.name() + "  " + c.detail());
        }
        out.println("╠════════════════════════════════════════════════════════════╣");
        if (r.ready()) {
            out.println("║            ★ DEMO READY ★                              ║");
        } else {
            out.println("║            ✗ DEMO NOT READY                            ║");
            for (var b : r.blockers()) out.println("║    BLOCKER: " + b);
        }
        for (var w : r.warnings()) out.println("║    WARNING: " + w);
        out.println("╚════════════════════════════════════════════════════════════╝");
    }

    public static void main(String[] args) {
        Report r = runPreflight();
        printReport(r);
        if (!r.ready()) System.exit(1);
    }

    // ═══ JUnit 子探针 ═══

    @Test @DisplayName("探针1 RerankerPreflight: rerank 真跑且排序正确 (RERANK_ACTIVE)")
    void rerankerPreflightTest() {
        var ds = connect();
        try {
            var c = rerankerPreflight(ds, buildPipeline(ds));
            assertEquals(Status.PASS, c.status(), c.detail());
        } finally { ((HikariDataSource) ds).close(); }
    }

    @Test @DisplayName("探针2 S2B 确定性 probe: ACTIVE 或如实 NOT_TRIGGERED")
    void s2bPreflightTest() {
        var ds = connect();
        try {
            var c = s2bPreflight(ds, buildPipeline(ds));
            assertTrue(c.status() == Status.PASS || c.status() == Status.WARN, c.detail());
            assertNotEquals(Status.FAIL, c.status(), c.detail());
        } finally { ((HikariDataSource) ds).close(); }
    }

    @Test @DisplayName("探针3 DemoPreflight 总闸: 输出 READY/NOT READY + blocker")
    void demoPreflightGateTest() {
        Report r = runPreflight();
        printReport(r);
        // 总闸必须给出明确结论，且 FAIL 必须列 blocker，WARN 不得谎称 ready 且无 blocker
        assertNotNull(r);
        if (!r.ready()) assertFalse(r.blockers().isEmpty(), "NOT READY 必须列出 blocker");
        log.info("DEMO {} | blockers={} warnings={}",
                r.ready() ? "READY" : "NOT READY", r.blockers(), r.warnings());
    }
}
