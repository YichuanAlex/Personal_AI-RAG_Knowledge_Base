package com.winning.ihs.agentrt.rag.eval;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.ingest.BgeEmbedder;
import com.winning.ihs.agentrt.rag.retrieve.BgeReranker;
import com.winning.ihs.agentrt.rag.retrieve.PgLexicalRetriever;
import com.winning.ihs.agentrt.rag.retrieve.RetrievalPipeline;
import com.winning.ihs.agentrt.rag.spi.VectorRecord;
import com.winning.ihs.agentrt.rag.store.PgVectorStore;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;

import static com.winning.ihs.agentrt.rag.eval.RetrievalReplay.ReplayContext;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Candidate pooling harness 运行器 —— 真 PG + 真 BGE，对 39 条 golden 生成候选池文件。
 *
 * <p>每 query 落 golden/retrieval/pool/&lt;queryId&gt;.json，含四路 union 及每候选来源 lane + 原始 rank。
 * DoD：39 条跑通生成 39 文件；抽验 1 条 union 数与各 lane 对得上。
 */
@Tag("eval")
@Tag("realpg")
class CandidatePoolBuilderTest {

    private static final Logger log = LoggerFactory.getLogger(CandidatePoolBuilderTest.class);

    private static final String PG_URL = "jdbc:postgresql://localhost:5435/agentrt?ssl=false&sslmode=disable&connectTimeout=10&loginTimeout=10";
    private static final String PG_USER = "agserver";
    private static final String PG_PASS = "agserver123";
    private static final String COLLECTION = "default";
    private static final String BGE_KEY = "sk-yvdwicadrwvhcarklfadyhpstyptrwxxaltnsolrtahhkysd";
    private static final int LANE_TOP_K = 20;
    private static final int RERANK_THROTTLE_MS = 3500;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static HikariDataSource ds;
    private static List<GoldenRef> goldenCases;
    private static Path poolDir;
    private static List<CandidatePoolBuilder.QueryPool> pools;

    /** golden 最小视图：pool 构建只需 queryId + query，解耦 T1 校验中的 golden schema 状态。 */
    private record GoldenRef(String queryId, String query) {}

    @BeforeAll
    static void setUp() throws Exception {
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
        props.setTopK(LANE_TOP_K);
        props.setMinScore(0.0);

        ds = new HikariDataSource();
        ds.setJdbcUrl(PG_URL);
        ds.setUsername(PG_USER);
        ds.setPassword(PG_PASS);
        ds.setPoolName("candidate-pool");
        ds.setMinimumIdle(1);
        ds.setMaximumPoolSize(4);

        var store = new PgVectorStore(props, ds);
        var embedder = new BgeEmbedder(props);
        var lexical = new PgLexicalRetriever(store);
        var reranker = new BgeReranker(props);
        var pipeline = new RetrievalPipeline(embedder, store, lexical, reranker, props, null);

        var ctx = new ReplayContext(pipeline, lexical, embedder, store,
                List.<VectorRecord>of(), props, "", COLLECTION);

        goldenCases = readGoldenRefs(resolveGoldenPath());
        assertFalse(goldenCases.isEmpty(), "golden cases must not be empty");
        log.info("读取 golden: {} cases", goldenCases.size());

        poolDir = resolvePoolDir();
        Files.createDirectories(poolDir);

        var builder = new CandidatePoolBuilder(ctx, LANE_TOP_K);
        pools = new ArrayList<>(goldenCases.size());
        for (var c : goldenCases) {
            // 节流：避免 BGE rerank TPM 限流 (429)
            Thread.sleep(RERANK_THROTTLE_MS);
            var pool = builder.build(c.queryId(), c.query());
            pools.add(pool);
            Files.writeString(poolDir.resolve(c.queryId() + ".json"),
                    MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(pool));
        }
        log.info("已生成 {} 个 pool 文件 -> {}", pools.size(), poolDir.toAbsolutePath());
    }

    @AfterAll
    static void tearDown() {
        if (ds != null) ds.close();
    }

    private static List<GoldenRef> readGoldenRefs(Path jsonlFile) throws Exception {
        var refs = new ArrayList<GoldenRef>();
        for (var line : Files.readAllLines(jsonlFile)) {
            if (line.isBlank()) continue;
            var node = MAPPER.readTree(line);
            refs.add(new GoldenRef(node.get("queryId").asText(), node.get("query").asText()));
        }
        return refs;
    }

    private static Path resolveGoldenPath() {
        for (var p : List.of(
                Paths.get("golden/retrieval/retrieval-golden.jsonl"),
                Paths.get("agentrt-rag/golden/retrieval/retrieval-golden.jsonl"),
                Paths.get("../agentrt-rag/golden/retrieval/retrieval-golden.jsonl"))) {
            if (Files.exists(p)) return p.toAbsolutePath();
        }
        return Paths.get("golden/retrieval/retrieval-golden.jsonl").toAbsolutePath();
    }

    private static Path resolvePoolDir() {
        for (var p : List.of(
                Paths.get("golden/retrieval"),
                Paths.get("agentrt-rag/golden/retrieval"),
                Paths.get("../agentrt-rag/golden/retrieval"))) {
            if (Files.exists(p)) return p.resolve("pool");
        }
        return Paths.get("golden/retrieval/pool");
    }

    @Test
    void generatesOnePoolFilePerQuery() {
        assertEquals(goldenCases.size(), pools.size(), "pool 数应与 golden 数一致");
        for (var c : goldenCases) {
            assertTrue(Files.exists(poolDir.resolve(c.queryId() + ".json")),
                    "pool 文件应存在: " + c.queryId());
        }
    }

    @Test
    void everyCandidateHasLaneProvenance() {
        for (var pool : pools) {
            assertTrue(pool.poolSize() > 0, "pool 不应为空: " + pool.queryId());
            for (var cand : pool.candidates()) {
                assertFalse(cand.lanes().isEmpty(),
                        "候选须有 lane 来源: " + pool.queryId() + "/" + cand.chunkId());
                for (var hit : cand.lanes()) {
                    assertTrue(hit.rank() >= 1, "lane rank 从 1 起: " + hit);
                }
            }
        }
    }

    @Test
    void unionCountMatchesLanes() {
        // 抽验第一条：由候选反推各 lane chunkId 集合，其并集大小应等于 poolSize
        var pool = pools.get(0);
        Map<String, Set<String>> laneMembers = new LinkedHashMap<>();
        Set<String> unionIds = new LinkedHashSet<>();
        for (var cand : pool.candidates()) {
            unionIds.add(cand.chunkId());
            for (var hit : cand.lanes()) {
                laneMembers.computeIfAbsent(hit.lane(), k -> new HashSet<>()).add(cand.chunkId());
            }
        }
        assertEquals(pool.poolSize(), pool.candidates().size(), "poolSize 应等于候选数");
        assertEquals(pool.poolSize(), unionIds.size(), "poolSize 应等于去重 chunkId 数");

        Set<String> recomputedUnion = new LinkedHashSet<>();
        laneMembers.values().forEach(recomputedUnion::addAll);
        assertEquals(unionIds.size(), recomputedUnion.size(), "各 lane 并集应等于 union");

        // laneCounts 与反推的 lane 成员数一致
        for (var e : pool.laneCounts().entrySet()) {
            int reconstructed = laneMembers.getOrDefault(e.getKey(), Set.of()).size();
            assertEquals(e.getValue(), reconstructed,
                    "lane " + e.getKey() + " count 与候选反推不一致 (" + pool.queryId() + ")");
        }

        // union 上界 = 各 lane 之和，下界 = 最大单 lane
        int sum = pool.laneCounts().values().stream().mapToInt(Integer::intValue).sum();
        int max = pool.laneCounts().values().stream().mapToInt(Integer::intValue).max().orElse(0);
        assertTrue(pool.poolSize() <= sum, "union 不应超过各 lane 之和");
        assertTrue(pool.poolSize() >= max, "union 不应小于最大单 lane");

        log.info("抽验 {}: poolSize={} laneCounts={}", pool.queryId(), pool.poolSize(), pool.laneCounts());
    }
}
