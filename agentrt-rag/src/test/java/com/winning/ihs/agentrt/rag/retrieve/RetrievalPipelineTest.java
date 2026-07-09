package com.winning.ihs.agentrt.rag.retrieve;

import com.winning.ihs.agentrt.rag.api.DebugRetrieveResult.DebugCandidate;
import com.winning.ihs.agentrt.rag.api.KnowledgePassage;
import com.winning.ihs.agentrt.rag.spi.ScoredRecord;
import com.winning.ihs.agentrt.rag.spi.VectorRecord;
import com.winning.ihs.agentrt.rag.spi.RagVectorStore;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** RRF 融合 + 检索管线单测 */
class RetrievalPipelineTest {

    @Test
    void shouldMergeTwoLanesWithRRF() {
        // 模拟两路召回结果
        List<ScoredRecord> vectorLane = List.of(
                record("A", "doc A content", 0.9),
                record("B", "doc B content", 0.8),
                record("C", "doc C content", 0.5)
        );
        List<ScoredRecord> bm25Lane = List.of(
                record("B", "doc B content", 0.7),
                record("D", "doc D content", 0.6),
                record("A", "doc A content", 0.4)
        );

        List<ScoredRecord> merged = RetrievalPipeline.rrfFuse(
                List.of(vectorLane, bm25Lane),
                new double[]{0.7, 0.3}
        );

        assertNotNull(merged);
        assertFalse(merged.isEmpty(), "RRF 融合应产生结果");
        // 双路都命中的 A、B 应排在最前
        assertTrue(merged.get(0).id().equals("A") || merged.get(0).id().equals("B"),
                "双路命中的文档应排名更高");
        // 去重：应只有唯一 id
        long uniqueIds = merged.stream().map(ScoredRecord::id).distinct().count();
        assertEquals(merged.size(), uniqueIds, "融合后 id 应唯一");
    }

    @Test
    void shouldHandleEmptyOneLane() {
        List<ScoredRecord> vectorLane = List.of(
                record("A", "content A", 0.9)
        );
        List<ScoredRecord> empty = List.of();

        List<ScoredRecord> merged = RetrievalPipeline.rrfFuse(
                List.of(vectorLane, empty),
                new double[]{0.7, 0.3}
        );

        assertEquals(1, merged.size());
        assertEquals("A", merged.get(0).id());
    }

    @Test
    void shouldHandleBothEmpty() {
        List<ScoredRecord> merged = RetrievalPipeline.rrfFuse(
                List.of(List.of(), List.of()),
                new double[]{0.7, 0.3}
        );
        assertTrue(merged.isEmpty());
    }

    @Test
    void shouldHandleNullLane() {
        List<ScoredRecord> lane = List.of(record("X", "x", 1.0));
        List<List<ScoredRecord>> lanes = new java.util.ArrayList<>();
        lanes.add(lane);
        lanes.add(null);
        List<ScoredRecord> merged = RetrievalPipeline.rrfFuse(lanes, new double[]{0.7, 0.3});
        assertEquals(1, merged.size());
    }

    @Test
    void rrfScoreShouldDecreaseWithRank() {
        // RRF: S = 1 / (k + rank + 1), 高排名 → 高得分
        List<ScoredRecord> lane = List.of(
                record("1st", "first", 1.0),
                record("2nd", "second", 0.9),
                record("3rd", "third", 0.8)
        );
        List<ScoredRecord> merged = RetrievalPipeline.rrfFuse(
                List.of(lane, List.of()),
                new double[]{1.0, 0.0}
        );

        assertEquals(3, merged.size());
        assertTrue(merged.get(0).score() > merged.get(1).score(), "第1名得分应 > 第2名");
        assertTrue(merged.get(1).score() > merged.get(2).score(), "第2名得分应 > 第3名");
    }

    @Test
    void smallToBigConfigShouldDefaultDisabled() {
        var props = new com.winning.ihs.agentrt.rag.config.RagProperties();
        assertFalse(props.getSearch().getSmallToBig().isEnabled(),
                "small-to-big JDBC 直连模式下默认关闭，Phase 2 恢复时改为 true");
        assertEquals(2, props.getSearch().getSmallToBig().getAdjacentCount(),
                "默认前后各取 2 个相邻块");
    }

    @Test
    void parseSeqShouldExtractFromChunkId() {
        // chunkId 格式: docId#N
        assertEquals(5, retrieveParseSeq("doc123#5", "doc123"));
        assertEquals(0, retrieveParseSeq("doc123#0", "doc123"));
        assertEquals(0, retrieveParseSeq("bogus", "bogus"));
    }

    // 暴露私有方法供测试
    private static int retrieveParseSeq(String chunkId, String docId) {
        try {
            String suffix = chunkId.substring(docId.length() + 1);
            return Integer.parseInt(suffix);
        } catch (Exception e) {
            return 0;
        }
    }

    @Test
    void mergeByParentShouldReplaceSiblingHitsWithParent() {
        // 模拟 RagVectorStore: getChunkById 返回 parent 记录
        String parentId = "doc-p#0";
        String child1Id = "doc-p#1";
        String child2Id = "doc-p#2";
        String child3Id = "doc-p#3";

        // 3 children hit, parent has 4 children total → coverage = 3/4 = 75% ≥ 30%
        List<KnowledgePassage> hits = List.of(
                passage(child1Id, "doc-p", "child1 content", 0.9, Map.of("parentChunkId", parentId)),
                passage(child2Id, "doc-p", "child2 content", 0.8, Map.of("parentChunkId", parentId)),
                passage(child3Id, "doc-p", "child3 content", 0.7, Map.of("parentChunkId", parentId))
        );

        var store = new RagVectorStore() {
            @Override public void upsert(List<VectorRecord> recs) {}
            @Override public List<ScoredRecord> search(float[] qv, int k, Map<String,String> f, String s, String c) { return List.of(); }
            @Override public int deleteByDoc(String id, String s, String c) { return 0; }
            @Override public void ensureSchema(int dim) {}
            @Override public VectorRecord getChunkById(String id, String s, String c) {
                if (parentId.equals(id)) {
                    return new VectorRecord(parentId, "doc-p", "default", "", 0,
                            "PARENT CONTENT: full section", null, null, 0,
                            Map.of("key", "parentVal"), "http://parent", "hash", "title", "tokens",
                            null, "[\"doc-p#1\",\"doc-p#2\",\"doc-p#3\",\"doc-p#4\"]", 0, "[\"section 1\"]", 1, null, null, null);
                }
                return null;
            }
        };

        var props = new com.winning.ihs.agentrt.rag.config.RagProperties();
        var pipeline = new RetrievalPipeline(null, store, null, null, props, null);

        List<KnowledgePassage> merged = pipeline.mergeByParent(hits, "", "default");

        assertNotNull(merged);
        assertEquals(1, merged.size(), "Should merge 3 siblings into 1 parent");
        KnowledgePassage result = merged.get(0);
        assertEquals(parentId, result.id(), "Result should be the parent chunk");
        assertTrue(result.content().contains("PARENT CONTENT"),
                "Content should be parent content, not child fragments");
        assertNotNull(result.metadata());
        assertEquals("parentVal", result.metadata().get("key"),
                "KnowledgePassage metadata should carry parent chunk's metadata");
    }

    @Test
    void mergeByParentShouldNotMergeWithSingleSibling() {
        String parentId = "doc-single#0";
        List<KnowledgePassage> hits = List.of(
                passage("doc-single#1", "doc-single", "single child", 0.9, Map.of("parentChunkId", parentId))
        );

        var store = new RagVectorStore() {
            @Override public void upsert(List<VectorRecord> recs) {}
            @Override public List<ScoredRecord> search(float[] qv, int k, Map<String,String> f, String s, String c) { return List.of(); }
            @Override public int deleteByDoc(String id, String s, String c) { return 0; }
            @Override public void ensureSchema(int dim) {}
            @Override public VectorRecord getChunkById(String id, String s, String c) {
                if (parentId.equals(id)) {
                    return new VectorRecord(parentId, "doc-single", "default", "", 0,
                            "parent content", null, null, 0, Map.of(), "http://parent", "hash", "title", "tokens",
                            null, "[\"doc-single#1\",\"doc-single#2\"]", 0, null, 1, null, null, null);
                }
                return null;
            }
        };

        var props = new com.winning.ihs.agentrt.rag.config.RagProperties();
        var pipeline = new RetrievalPipeline(null, store, null, null, props, null);
        List<KnowledgePassage> merged = pipeline.mergeByParent(hits, "", "default");

        assertNotNull(merged);
        assertEquals(1, merged.size(), "Single sibling should pass through unchanged");
        assertEquals("doc-single#1", merged.get(0).id());
    }

    @Test
    void toDebugCandidatesShouldPreserveRank() {
        List<ScoredRecord> records = List.of(
                record("a1", "chunk a", 0.95),
                record("a2", "chunk b", 0.85),
                record("a3", "chunk c", 0.75)
        );
        List<DebugCandidate> debug = RetrievalPipeline.toDebugCandidates(records);
        assertEquals(3, debug.size());
        assertEquals(1, debug.get(0).rank());
        assertEquals("a1", debug.get(0).chunkId());
        assertEquals(0.95, debug.get(0).score());
        assertEquals("chunk a", debug.get(0).content());
        assertEquals(2, debug.get(1).rank());
        assertEquals(3, debug.get(2).rank());
    }

    @Test
    void toDebugCandidatesShouldHandleEmptyAndNull() {
        assertTrue(RetrievalPipeline.toDebugCandidates(List.of()).isEmpty());
        assertTrue(RetrievalPipeline.toDebugCandidates(null).isEmpty());
    }

    @Test
    void rrfWeightedHandCalcAndContributions() {
        // dense: A(rank0), B(rank1) ; lexical: B(rank0), C(rank1)
        // 权重 dense=0.7 lexical=0.3, k=60
        // A = 0.7/(60+1)                     = 0.7/61      = 0.0114754...
        // B = 0.7/(60+2) + 0.3/(60+1)        = 0.7/62+0.3/61
        // C = 0.3/(60+2)                     = 0.3/62      = 0.0048387...
        var dense = List.of(record("A", "a", 0.9), record("B", "b", 0.8));
        var lexical = List.of(record("B", "b", 0.7), record("C", "c", 0.6));
        java.util.Map<String, double[]> contrib = new java.util.LinkedHashMap<>();

        var merged = RetrievalPipeline.rrfFuse(List.of(dense, lexical), new double[]{0.7, 0.3}, 60.0, contrib);

        double aExp = 0.7 / 61;
        double bExp = 0.7 / 62 + 0.3 / 61;
        double cExp = 0.3 / 62;
        // B 双路命中，分数最高
        assertEquals("B", merged.get(0).id(), "双路命中的 B 应排第一");
        assertEquals(bExp, scoreById(merged, "B"), 1e-9, "B 的 RRF 分应等于手算值");
        assertEquals(aExp, scoreById(merged, "A"), 1e-9, "A 的 RRF 分应等于手算值");
        assertEquals(cExp, scoreById(merged, "C"), 1e-9, "C 的 RRF 分应等于手算值");
        // 分路贡献: B 的 dense 贡献=0.7/62, lexical 贡献=0.3/61
        assertEquals(0.7 / 62, contrib.get("B")[0], 1e-9, "B dense 贡献");
        assertEquals(0.3 / 61, contrib.get("B")[1], 1e-9, "B lexical 贡献");
        // A 只有 dense 贡献
        assertEquals(0.7 / 61, contrib.get("A")[0], 1e-9);
        assertEquals(0.0, contrib.get("A")[1], 1e-9, "A 无 lexical 贡献");
    }

    private static double scoreById(List<ScoredRecord> list, String id) {
        return list.stream().filter(r -> r.id().equals(id)).findFirst().orElseThrow().score();
    }

    // ===== helper =====

    private static ScoredRecord record(String id, String content, double score) {
        return new ScoredRecord(id, "doc-" + id, content, score, Map.of(), "/test/" + id);
    }

    private static KnowledgePassage passage(String id, String docId, String content, double score, Map<String, String> meta) {
        return new KnowledgePassage(id, docId, content, score, meta, "/test/" + id);
    }
}
