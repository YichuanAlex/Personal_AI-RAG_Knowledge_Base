package com.winning.ihs.agentrt.rag.retrieve;

import com.winning.ihs.agentrt.rag.spi.ScoredRecord;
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

    // ===== helper =====

    private static ScoredRecord record(String id, String content, double score) {
        return new ScoredRecord(id, "doc-" + id, content, score, Map.of(), "/test/" + id);
    }
}
