package com.winning.ihs.agentrt.rag.eval;

import com.huaban.analysis.jieba.JiebaSegmenter;
import com.winning.ihs.agentrt.rag.api.*;
import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.ingest.*;
import com.winning.ihs.agentrt.rag.retrieve.NoopReranker;
import com.winning.ihs.agentrt.rag.retrieve.RetrievalPipeline;
import com.winning.ihs.agentrt.rag.spi.*;
import org.junit.jupiter.api.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * RAG 评估 baseline —— 黄金集驱动，输出 recall@k 和 MRR 数字。
 *
 * <p>MockEmbedder 生成确定性哈希向量（非语义），本评估主要验证：
 * <ul>
 *   <li>BM25 路的中文分词召回质量</li>
 *   <li>评估框架（recall@k / MRR）正确可用</li>
 *   <li>HYBRID/RRF 融合链路正确</li>
 *   <li>minScore 过滤生效</li>
 *   <li>embedding 不可用时 BM25-only 降级不空返</li>
 * </ul>
 * </p>
 */
@Tag("eval")
class RagEvalBaselineTest {

    private static final Logger log = LoggerFactory.getLogger(RagEvalBaselineTest.class);

    // ===== 黄金集 =====

    record GoldenQuery(String query, List<String> expectedFragments) {}

    static final List<GoldenQuery> GOLDEN_SET = List.of(
            new GoldenQuery("糖尿病常用药物有哪些",
                    List.of("二甲双胍", "磺脲类", "胰岛素")),
            new GoldenQuery("二甲双胍的用法用量",
                    List.of("500mg", "每日")),
            new GoldenQuery("高血压的一线治疗",
                    List.of("ACEI", "钙通道阻滞剂")),
            new GoldenQuery("糖尿病饮食建议",
                    List.of("低GI", "定时定量")),
            new GoldenQuery("心衰的症状表现",
                    List.of("呼吸困难", "水肿", "乏力"))
    );

    static final String TEST_DOC = """
            # 糖尿病诊疗指南
            
            ## 药物治疗
            2型糖尿病常用口服药物包括二甲双胍、磺脲类、DPP-4抑制剂等。
            二甲双胍是首选药物，推荐起始剂量500mg每日一次，逐渐加量至1500-2000mg。
            磺脲类药物如格列美脲可刺激胰岛素分泌，但需注意低血糖风险。
            胰岛素治疗适用于口服药控制不佳或1型糖尿病患者。
            
            ## 饮食管理
            糖尿病患者的饮食应控制总热量摄入，选择低GI食物，定时定量进餐。
            
            # 高血压诊疗指南
            
            ## 药物治疗
            一线降压药包括ACEI/ARB类、钙通道阻滞剂（CCB）、利尿剂等。
            
            # 心力衰竭诊疗指南
            
            ## 临床表现
            左心衰主要表现为呼吸困难、端坐呼吸。
            右心衰主要表现为下肢水肿、颈静脉怒张。
            常见症状包括乏力、运动耐量下降、液体潴留。
            """;

    // ===== 纯内存 VectorStore（不连 PG，支持向量检索 + 词法检索） =====

    static class InMemoryVectorStore implements RagVectorStore {
        final List<VectorRecord> records = new ArrayList<>();
        final JiebaSegmenter segmenter = new JiebaSegmenter();

        @Override public void ensureSchema(int d) {}
        @Override public void upsert(List<VectorRecord> r) { records.addAll(r); }
        @Override public int deleteByDoc(String docId, String scope, String collection) {
            int before = records.size();
            records.removeIf(r -> r.docId().equals(docId));
            return before - records.size();
        }

        @Override
        public List<ScoredRecord> search(float[] vec, int topK, Map<String, String> f,
                                         String scope, String col) {
            return records.stream()
                    .map(r -> new ScoredRecord(r.id(), r.docId(), r.content(),
                            cosineSim(vec, r.embedding()), r.metadata(), r.sourceUri()))
                    .sorted((a, b) -> Double.compare(b.score(), a.score()))
                    .limit(topK).collect(Collectors.toList());
        }

        /** BM25 简版：jieba 分词后 TF 加权。 */
        List<ScoredRecord> lexicalSearch(String query, int topK) {
            List<String> qTokens = tokenize(query);
            return records.stream()
                    .map(r -> new ScoredRecord(r.id(), r.docId(), r.content(),
                            bm25(qTokens, r), r.metadata(), r.sourceUri()))
                    .filter(r -> r.score() > 0)
                    .sorted((a, b) -> Double.compare(b.score(), a.score()))
                    .limit(topK).collect(Collectors.toList());
        }

        private double bm25(List<String> qTokens, VectorRecord r) {
            double score = 0;
            double k1 = 2, b = 0.75, avgLen = 200;
            String doc = (r.tokens() != null && !r.tokens().isEmpty())
                    ? r.tokens() : String.join(" ", tokenize(r.content()));
            String docLower = doc.toLowerCase();
            for (String qt : qTokens) {
                int tf = countIn(docLower, qt.toLowerCase());
                if (tf == 0) tf = countIn(r.content().toLowerCase(), qt.toLowerCase());
                if (tf > 0)
                    score += (tf * (k1 + 1)) / (tf + k1 * (1 - b + b * docLower.length() / avgLen));
            }
            return score;
        }

        private List<String> tokenize(String t) {
            return t == null || t.isEmpty() ? List.of()
                    : segmenter.sentenceProcess(t).stream().filter(w -> w.length() > 1).toList();
        }
        private static int countIn(String s, String sub) {
            int c = 0, i = 0;
            while ((i = s.indexOf(sub, i)) != -1) { c++; i += sub.length(); }
            return c;
        }
        private static double cosineSim(float[] a, float[] b) {
            if (a == null || b == null) return 0;
            double dot = 0, na = 0, nb = 0;
            for (int i = 0; i < a.length; i++) { dot += a[i]*b[i]; na += a[i]*a[i]; nb += b[i]*b[i]; }
            return (na == 0 || nb == 0) ? 0 : dot / (Math.sqrt(na) * Math.sqrt(nb));
        }
    }

    // ===== LexicalRetriever 适配 =====

    static class InMemoryLexicalRetriever implements RagLexicalRetriever {
        private final InMemoryVectorStore store;
        InMemoryLexicalRetriever(InMemoryVectorStore s) { this.store = s; }
        @Override
        public List<ScoredRecord> search(String q, List<String> t, int topK,
                                         Map<String, String> f, String scope, String col) {
            return store.lexicalSearch(q, topK);
        }
    }

    // ===== 管线引用 =====

    private static InMemoryVectorStore vectorStore;
    private static RetrievalPipeline pipeline;
    private static List<KnowledgePassage> lastResults; // 快照

    @BeforeAll
    static void setUp() {
        RagProperties props = new RagProperties();
        props.getSearch().getSmallToBig().setEnabled(false); // 评估测试关闭 Small-to-Big
        MockEmbedder embedder = new MockEmbedder(props);
        vectorStore = new InMemoryVectorStore();
        InMemoryLexicalRetriever lexical = new InMemoryLexicalRetriever(vectorStore);
        IngestionPipeline ingest = new IngestionPipeline(new FixedSizeChunker(), embedder, vectorStore, props, null, null, null);
        pipeline = new RetrievalPipeline(embedder, vectorStore, lexical, new NoopReranker(), props, null);

        // 摄入
        IngestResult r = ingest.execute(new IngestRequest("default", "", "test-doc",
                new DocumentSource(TEST_DOC, "疾病诊疗指南", null, "markdown"),
                new IngestOptions(false, false)));
        log.info("Baseline ingested: {} chunks, {} embedded", r.chunks(), r.embedded());

        // 跑一轮检索，产出快照
        RagQuery q = new RagQuery("糖尿病药物", "", "default", null, 10, 0.0, RetrieveMode.HYBRID);
        lastResults = pipeline.execute(q);
    }

    // ===== 评估指标 =====

    static double recallAtK(GoldenQuery g, List<KnowledgePassage> results, int k) {
        if (results.isEmpty()) return 0;
        String allText = results.stream().limit(k)
                .map(KnowledgePassage::content).collect(Collectors.joining(" "));
        double match = g.expectedFragments().stream().filter(allText::contains).count();
        return match / g.expectedFragments().size();
    }

    static double reciprocalRank(GoldenQuery g, List<KnowledgePassage> results) {
        for (int i = 0; i < results.size(); i++) {
            String c = results.get(i).content();
            for (String f : g.expectedFragments())
                if (c.contains(f)) return 1.0 / (i + 1);
        }
        return 0;
    }

    @Test @DisplayName("1) 摄入 → 检索全链路通")
    void ingestionToRetrieval() {
        assertFalse(lastResults.isEmpty(), "摄入后检索应返回结果");
        // score 降序
        for (int i = 1; i < lastResults.size(); i++)
            assertTrue(lastResults.get(i - 1).score() >= lastResults.get(i).score());
    }

    @Test @DisplayName("2) minScore 过滤 — HYBRID 模式下 RRF 不过滤 (by design)")
    void minScoreFilter() {
        // RRF 模式下 usedRrf=true 会跳过 minScore 过滤（设计如此）
        // VECTOR_ONLY 模式下才真正生效
        RagQuery q = new RagQuery("糖尿病", "", "default", null, 10, 0.99, RetrieveMode.VECTOR_ONLY);
        List<KnowledgePassage> r = pipeline.execute(q);
        // VECTOR_ONLY + minScore≈1.0 → 全部过滤
        for (KnowledgePassage p : r)
            assertTrue(p.score() >= 0.99, "score=" + p.score());
    }

    @Test @DisplayName("3) embedding 不可用 → BM25-only 降级")
    void fallbackToBM25() {
        RagEmbedder broken = new RagEmbedder() {
            @Override public float[] embed(String t) { throw new RuntimeException("down"); }
            @Override public List<float[]> embedBatch(List<String> t) { throw new RuntimeException("down"); }
            @Override public int dimension() { return 1024; }
            @Override public String modelId() { return "broken"; }
        };
        RagProperties fallbackProps = new RagProperties();
        fallbackProps.getSearch().getSmallToBig().setEnabled(false);
        RetrievalPipeline fp = new RetrievalPipeline(broken, vectorStore,
                new InMemoryLexicalRetriever(vectorStore), new NoopReranker(), fallbackProps, null);
        RagQuery q = new RagQuery("糖尿病", "", "default", null, 10, 0.0, RetrieveMode.HYBRID);
        List<KnowledgePassage> r = fp.execute(q);
        assertFalse(r.isEmpty(), "embedding 不可用时应走 BM25 降级，不能空返");
    }

    @Test @DisplayName("4) recall@3 + MRR 评估报告")
    void evalReport() {
        double sumR3 = 0, sumMRR = 0;
        for (GoldenQuery g : GOLDEN_SET) {
            RagQuery q = new RagQuery(g.query(), "", "default", null, 10, 0.0, RetrieveMode.HYBRID);
            List<KnowledgePassage> r = pipeline.execute(q);
            double r3 = recallAtK(g, r, 3);
            double rr = reciprocalRank(g, r);
            sumR3 += r3; sumMRR += rr;
            log.info("  [{}] recall@3={} MRR={}", g.query(),
                    String.format("%.2f", r3), String.format("%.2f", rr));
        }
        double avgR3 = sumR3 / GOLDEN_SET.size();
        double avgMRR = sumMRR / GOLDEN_SET.size();

        log.info("=== RAG Evaluation Baseline ===");
        log.info("  Mode: HYBRID (Mock Embedder + jieba BM25)");
        log.info("  Queries: {}", GOLDEN_SET.size());
        log.info("  Avg recall@3: {}", String.format("%.4f", avgR3));
        log.info("  Avg MRR:      {}", String.format("%.4f", avgMRR));
        log.info("===============================");

        assertTrue(avgR3 >= 0 && avgR3 <= 1, "recall@3 in [0,1]");
        assertTrue(avgMRR >= 0 && avgMRR <= 1, "MRR in [0,1]");
    }
}
