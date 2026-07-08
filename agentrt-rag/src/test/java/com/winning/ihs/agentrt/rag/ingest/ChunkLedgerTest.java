package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.spi.*;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ChunkLedger 守恒对账单测 —— OK 场景 + SILENT_LOSS 场景。
 */
class ChunkLedgerTest {

    // ============ 场景 1: OK — 全量覆盖 ============

    @Test
    void ok_fullCoverage() {
        List<DocumentBlock> blocks = List.of(
            b("hdr", DocumentBlock.BlockType.HEADER, 1, 0, "机密文件", List.of()),
            b("h1", DocumentBlock.BlockType.HEADING, 1, 1, "第一章", List.of("第一章")),
            b("t1", DocumentBlock.BlockType.TEXT, 1, 2, "第一章正文内容", List.of("第一章")),
            b("h12", DocumentBlock.BlockType.HEADING, 1, 3, "1.1 小节", List.of("第一章", "1.1 小节")),
            b("t2", DocumentBlock.BlockType.TEXT, 1, 4, "小节正文内容", List.of("第一章", "1.1 小节")),
            b("tab", DocumentBlock.BlockType.TABLE, 1, 5, "|A|B|\n|---|---|\n|1|2|", List.of("第一章")),
            b("ftr", DocumentBlock.BlockType.FOOTER, 1, 6, "第 1 页", List.of()),
            b("h3", DocumentBlock.BlockType.HEADING, 1, 7, "第二章", List.of("第二章")),
            b("t3", DocumentBlock.BlockType.TEXT, 1, 8, "第二章正文", List.of("第二章"))
        );

        // Construct chunks that fully cover all blocks
        List<HierarchicalChunk> chunks = new ArrayList<>();
        // chunk_0: header+footer (level 0, root)
        chunks.add(hc(0, "机密文件\n\n第 1 页", null, 0, List.of("hdr", "ftr"), 10, 0, List.of(), List.of("chunk_1", "chunk_3", "chunk_4")));
        // chunk_1: 第一章 section (level 1, parent=chunk_0)
        chunks.add(hc(1, "## 第一章\n第一章正文内容", "chunk_0", 1, List.of("t1"), 20, 1, List.of("第一章"), List.of("chunk_2")));
        // chunk_2: 1.1 小节 (level 2, parent=chunk_1)
        chunks.add(hc(2, "## 第一章\n## 1.1 小节\n小节正文内容", "chunk_1", 2, List.of("t2"), 25, 2, List.of("第一章", "1.1 小节"), List.of()));
        // chunk_3: table (level 1, parent=chunk_0)
        chunks.add(hc(3, "## 第一章\n|A|B|\n|---|---|\n|1|2|", "chunk_0", 1, List.of("tab"), 15, 1, List.of("第一章"), List.of()));
        // chunk_4: 第二章 (level 1, parent=chunk_0)
        chunks.add(hc(4, "## 第二章\n第二章正文", "chunk_0", 1, List.of("t3"), 18, 1, List.of("第二章"), List.of()));

        ParsedArtifact artifact = makeArtifact(blocks);
        ChunkLedgerReport report = ChunkLedger.inspect(artifact, chunks);

        assertEquals("OK", report.status(), "Expected OK status when all blocks covered");
        assertEquals(blocks.size(), report.totalBlocks(), "totalBlocks should match non-rejected count");
        assertEquals(blocks.size(), report.coveredBlocks(), "All blocks should be covered");
        assertTrue(report.uncoveredBlockIds().isEmpty(), "No uncovered block IDs");
        assertTrue(report.orphanChunkIds().isEmpty(), "No orphan chunks");
        assertTrue(report.lineageIntact(), "Lineage should be intact");
        assertEquals(5, report.totalChunks(), "Should have 5 chunks");
        assertTrue(report.tokenMin() > 0, "tokenMin should be > 0");
        assertTrue(report.tokenMax() >= report.tokenMin(), "tokenMax >= tokenMin");
        assertTrue(report.tokenAvg() > 0, "tokenAvg should be > 0");
        assertTrue(report.warnings().isEmpty(), "No warnings expected");
    }

    // ============ 场景 2: SILENT_LOSS — 丢块场景 ============

    @Test
    void silentLoss_missingBlock() {
        // Block "t2" with text "这段文字消失了" is never put into any chunk
        List<DocumentBlock> blocks = List.of(
            b("h1", DocumentBlock.BlockType.HEADING, 1, 0, "标题", List.of("标题")),
            b("t1", DocumentBlock.BlockType.TEXT, 1, 1, "正常文字", List.of("标题")),
            b("t2", DocumentBlock.BlockType.TEXT, 1, 2, "这段文字消失了", List.of("标题")),
            b("h2", DocumentBlock.BlockType.HEADING, 1, 3, "其他", List.of("其他")),
            b("t3", DocumentBlock.BlockType.TEXT, 1, 4, "其他文字", List.of("其他"))
        );

        // Chunks only cover t1, h1, h2, t3 — NOT t2
        List<HierarchicalChunk> chunks = new ArrayList<>();
        chunks.add(hc(0, "标题", null, 0, List.of("h1"), 5, 0, List.of(), List.of("chunk_1", "chunk_2")));
        chunks.add(hc(1, "正常文字", "chunk_0", 1, List.of("t1"), 10, 1, List.of("标题"), List.of()));
        chunks.add(hc(2, "其他\n其他文字", "chunk_0", 1, List.of("h2", "t3"), 12, 1, List.of("其他"), List.of()));

        ParsedArtifact artifact = makeArtifact(blocks);
        ChunkLedgerReport report = ChunkLedger.inspect(artifact, chunks);

        assertEquals("SILENT_LOSS", report.status(), "Expected SILENT_LOSS when blocks are missing");
        assertEquals(blocks.size(), report.totalBlocks(), "totalBlocks should match non-rejected count");
        assertEquals(blocks.size() - 1, report.coveredBlocks(), "One block should be uncovered");
        assertFalse(report.uncoveredBlockIds().isEmpty(), "Should have uncovered block IDs");
        assertTrue(report.uncoveredBlockIds().contains("t2"),
            "t2 should be in uncoveredBlockIds: " + report.uncoveredBlockIds());
        assertTrue(report.orphanChunkIds().isEmpty(), "No orphan chunks");
        assertTrue(report.lineageIntact(), "Lineage should still be intact");
        assertEquals(3, report.totalChunks(), "Should have 3 chunks");
    }

    // ============ 场景 3: SILENT_LOSS — orphan parent ============

    @Test
    void silentLoss_orphanChunk() {
        List<DocumentBlock> blocks = List.of(
            b("h1", DocumentBlock.BlockType.HEADING, 1, 0, "标题", List.of("标题")),
            b("t1", DocumentBlock.BlockType.TEXT, 1, 1, "正文", List.of("标题"))
        );

        // chunk_1 has parentChunkId="chunk_999" which does not exist
        List<HierarchicalChunk> chunks = new ArrayList<>();
        chunks.add(hc(0, "标题", null, 0, List.of("h1"), 5, 0, List.of(), List.of("chunk_1")));
        chunks.add(hc(1, "正文", "chunk_999", 1, List.of("t1"), 10, 1, List.of("标题"), List.of()));

        ParsedArtifact artifact = makeArtifact(blocks);
        ChunkLedgerReport report = ChunkLedger.inspect(artifact, chunks);

        assertFalse(report.orphanChunkIds().isEmpty(), "Should have orphan chunks");
        assertTrue(report.orphanChunkIds().get(0).contains("chunk_999"),
            "Orphan should reference missing parent chunk_999");
        assertEquals("SILENT_LOSS", report.status(), "Orphan chunks should cause SILENT_LOSS");
    }

    // ============ 辅助方法 ============

    private static DocumentBlock b(String id, DocumentBlock.BlockType type, int page,
                                    int order, String text, List<String> headingPath) {
        return new DocumentBlock(id, type, page, order, text, text, null, null,
                headingPath, null, Map.of(), DocumentBlock.BlockQuality.ACCEPTED);
    }

    private static HierarchicalChunk hc(int seq, String content, String parentChunkId,
                                         int chunkLevel, List<String> regionIds,
                                         int tokenCount, int pageNo,
                                         List<String> headingPath, List<String> childrenChunkIds) {
        return new HierarchicalChunk(seq, content, null, tokenCount, Map.of(),
                parentChunkId, childrenChunkIds, chunkLevel,
                headingPath, regionIds, null, pageNo, null);
    }

    private static ParsedArtifact makeArtifact(List<DocumentBlock> blocks) {
        return new ParsedArtifact("test-doc", "test.md", "text/markdown", "test", "1", null,
                blocks.stream().mapToInt(DocumentBlock::pageNumber).max().orElse(1),
                null, null, null, null, null, null,
                blocks, null, ParsedArtifact.ArtifactStatus.SUCCESS, null, Instant.now());
    }
}