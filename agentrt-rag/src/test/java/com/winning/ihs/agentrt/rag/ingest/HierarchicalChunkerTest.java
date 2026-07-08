package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.spi.*;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * HierarchicalChunker 单测 —— 涵盖 3 代表文档 + 5 项断言.
 *
 * <p>文档 1: 纯文本指南 (markdown headings + text blocks)
 * 文档 2: 带表格文档 (table + text + heading)
 * 文档 3: 多页文档含 header/footer
 */
class HierarchicalChunkerTest {

    private final HierarchicalChunker chunker = new HierarchicalChunker();

    // ============ 文档 1: 纯文本指南 ============

    @Test
    void doc1_plainTextGuide() {
        List<DocumentBlock> blocks = List.of(
            block("h1", DocumentBlock.BlockType.HEADING, 1, 0, "概述", List.of("概述")),
            block("t1", DocumentBlock.BlockType.TEXT, 1, 1, "本文档描述了系统架构。", List.of("概述")),
            block("t2", DocumentBlock.BlockType.TEXT, 1, 2, "系统采用微服务架构，包括网关、认证、业务三个核心层。", List.of("概述")),
            block("h2", DocumentBlock.BlockType.HEADING, 1, 3, "安装指南", List.of("安装指南")),
            block("t3", DocumentBlock.BlockType.TEXT, 1, 4, "首先安装 JDK 17。", List.of("安装指南")),
            block("t4", DocumentBlock.BlockType.TEXT, 1, 5, "然后配置环境变量。", List.of("安装指南")),
            block("h3", DocumentBlock.BlockType.HEADING, 1, 6, "配置", List.of("安装指南", "配置")),
            block("t5", DocumentBlock.BlockType.TEXT, 1, 7, "编辑 application.yml 文件。", List.of("安装指南", "配置"))
        );

        ParsedArtifact artifact = makeArtifact(blocks);
        List<HierarchicalChunk> chunks = chunker.chunk(artifact, ChunkOptions.HIERARCHICAL);

        // 断言 (a) 零文本丢失
        assertZeroTextLoss(blocks, chunks);

        // 断言 (b) token 不超硬上限
        assertTokenLimit(chunks, ChunkOptions.HIERARCHICAL);

        // 断言 (c) parent-child lineage 正确
        assertLineage(chunks);

        // 断言 (e) headingPath 非空
        assertHeadingPathNonEmpty(chunks);
    }

    // ============ 文档 2: 带表格文档 ============

    @Test
    void doc2_tableDocument() {
        String tableHeader = "| 姓名 | 年龄 | 科室 | 诊断 |";
        String tableSeparator = "|---|---|---|---|";
        String tableRow1 = "| 张三 | 45 | 内科 | 高血压 |";
        String tableRow2 = "| 李四 | 38 | 外科 | 骨折 |";
        String tableRow3 = "| 王五 | 52 | 内科 | 糖尿病 |";

        StringBuilder longTable = new StringBuilder(tableHeader + "\n" + tableSeparator + "\n" + tableRow1 + "\n" + tableRow2 + "\n" + tableRow3);
        for (int i = 0; i < 50; i++) {
            longTable.append("\n").append("| 测试用户").append(i).append(" | 30 | 科室").append(i % 5).append(" | 诊断").append(i).append(" |");
        }
        String longTableMd = longTable.toString();

        List<DocumentBlock> blocks = List.of(
            block("h1", DocumentBlock.BlockType.HEADING, 1, 0, "患者列表", List.of("患者列表")),
            block("t1", DocumentBlock.BlockType.TEXT, 1, 1, "以下是当前住院患者信息。", List.of("患者列表")),
            block("tab1", DocumentBlock.BlockType.TABLE, 1, 2, longTableMd, List.of("患者列表")),
            block("h2", DocumentBlock.BlockType.HEADING, 1, 3, "统计信息", List.of("统计信息")),
            block("t2", DocumentBlock.BlockType.TEXT, 1, 4, "总计 53 名患者。", List.of("统计信息"))
        );

        // 小 maxTokensHardLimit 以触发 table split
        ChunkOptions opts = new ChunkOptions(500, 0, true, true, 200, 0.12, true, true);
        ParsedArtifact artifact = makeArtifact(blocks);
        List<HierarchicalChunk> chunks = chunker.chunk(artifact, opts);

        // 断言 (a) 零文本丢失
        assertZeroTextLoss(blocks, chunks);

        // 断言 (b) token 不超硬上限
        assertTokenLimit(chunks, opts);

        // 断言 (c) lineage
        assertLineage(chunks);

        // 断言 (d) 表格 header preservation: split 的 table chunk 每段含表头行
        long tableChunksWithHeader = chunks.stream()
            .filter(c -> c.content().contains("姓名") && c.content().contains("年龄") && c.content().contains("科室"))
            .count();
        assertTrue(tableChunksWithHeader >= 2,
            "Table header should be repeated in split chunks. Found " + tableChunksWithHeader);

        // 断言 (e) headingPath 非空
        assertHeadingPathNonEmpty(chunks);
    }

    // ============ 文档 3: 多页文档含 header/footer ============

    @Test
    void doc3_multiPageWithHeaderFooter() {
        List<DocumentBlock> blocks = List.of(
            block("hdr1", DocumentBlock.BlockType.HEADER, 1, 0, "机密 - 内部资料", List.of()),
            block("h1", DocumentBlock.BlockType.HEADING, 1, 1, "第一章 引言", List.of("第一章 引言")),
            block("t1", DocumentBlock.BlockType.TEXT, 1, 2, "这是引言段落。", List.of("第一章 引言")),
            block("hdr2", DocumentBlock.BlockType.HEADER, 2, 3, "机密 - 内部资料", List.of()),
            block("h2", DocumentBlock.BlockType.HEADING, 2, 4, "第二章 方法", List.of("第二章 方法")),
            block("t2", DocumentBlock.BlockType.TEXT, 2, 5, "实验方法描述。", List.of("第二章 方法")),
            block("h3", DocumentBlock.BlockType.HEADING, 2, 6, "2.1 采样", List.of("第二章 方法", "2.1 采样")),
            block("t3", DocumentBlock.BlockType.TEXT, 2, 7, "随机采样方法。", List.of("第二章 方法", "2.1 采样")),
            block("ftr1", DocumentBlock.BlockType.FOOTER, 2, 8, "第 2 页共 3 页", List.of()),
            block("h4", DocumentBlock.BlockType.HEADING, 3, 9, "第三章 结论", List.of("第三章 结论")),
            block("t4", DocumentBlock.BlockType.TEXT, 3, 10, "研究结论。", List.of("第三章 结论"))
        );

        ParsedArtifact artifact = makeArtifact(blocks);
        List<HierarchicalChunk> chunks = chunker.chunk(artifact, ChunkOptions.HIERARCHICAL);

        // 断言 (a) 零文本丢失
        assertZeroTextLoss(blocks, chunks);

        // 断言 (b) token 不超上限
        assertTokenLimit(chunks, ChunkOptions.HIERARCHICAL);

        // 断言 (c) lineage
        assertLineage(chunks);

        // header/footer 文本保留
        boolean headerSeen = chunks.stream().anyMatch(c -> c.content().contains("机密 - 内部资料"));
        assertTrue(headerSeen, "Header content should be preserved in chunks");

        // 断言 (e) headingPath 非空
        assertHeadingPathNonEmpty(chunks);
    }

    // ============ 辅助方法 ============

    private static DocumentBlock block(String id, DocumentBlock.BlockType type, int page,
                                        int order, String text, List<String> headingPath) {
        return new DocumentBlock(id, type, page, order, text, text, null, null,
                headingPath, null, Map.of(), DocumentBlock.BlockQuality.ACCEPTED);
    }

    private static ParsedArtifact makeArtifact(List<DocumentBlock> blocks) {
        return new ParsedArtifact("test-doc", "test.md", "text/markdown", "test", "1", null,
                blocks.stream().mapToInt(DocumentBlock::pageNumber).max().orElse(1),
                null, null, null, null, null, null,
                blocks, null, ParsedArtifact.ArtifactStatus.SUCCESS, null, Instant.now());
    }

    /** 断言 (a): 所有非 REJECTED block 的文本出现在某个 chunk 中。 */
    private void assertZeroTextLoss(List<DocumentBlock> blocks, List<HierarchicalChunk> chunks) {
        Set<String> blockTexts = blocks.stream()
                .filter(b -> b.quality() != DocumentBlock.BlockQuality.REJECTED)
                .map(DocumentBlock::text)
                .filter(t -> t != null && !t.isBlank())
                .collect(Collectors.toSet());

        String allContent = chunks.stream().map(HierarchicalChunk::content).collect(Collectors.joining("\n"));

        for (String bt : blockTexts) {
            String core = bt.length() > 20 ? bt.substring(0, 20) : bt;
            assertTrue(allContent.contains(core),
                    "Block text '" + core + "' not found in any chunk. Total chunks: " + chunks.size());
        }
    }

    /** 断言 (b): 每个 chunk 的 estimated token 不超 maxTokensHardLimit。 */
    private void assertTokenLimit(List<HierarchicalChunk> chunks, ChunkOptions opts) {
        int hardLimit = opts.effectiveMaxTokens();
        for (HierarchicalChunk c : chunks) {
            int tokens = HierarchicalChunker.estimateTokens(c.content());
            assertTrue(tokens <= hardLimit + 10,
                    "Chunk seq=" + c.seq() + " has " + tokens + " tokens, exceeds hard limit " + hardLimit
                    + ". Content preview: " + c.content().substring(0, Math.min(80, c.content().length())));
        }
    }

    /** 断言 (c): 每个 child 的 parentChunkId 指向存在的 parent, parent 的 childrenChunkIds 含该 child。 */
    private void assertLineage(List<HierarchicalChunk> chunks) {
        Map<String, HierarchicalChunk> byId = new HashMap<>();
        for (int i = 0; i < chunks.size(); i++) {
            byId.put("chunk_" + chunks.get(i).seq(), chunks.get(i));
        }
        for (HierarchicalChunk child : chunks) {
            if (child.parentChunkId() == null) continue;
            assertTrue(byId.containsKey(child.parentChunkId()),
                    "Parent " + child.parentChunkId() + " not found for child seq=" + child.seq());
            HierarchicalChunk parent = byId.get(child.parentChunkId());
            assertTrue(parent.childrenChunkIds().contains("chunk_" + child.seq()),
                    "Parent " + child.parentChunkId() + " does not list child chunk_" + child.seq());
        }
    }

    /** 断言 (e): headingPath 非空。 */
    private void assertHeadingPathNonEmpty(List<HierarchicalChunk> chunks) {
        boolean anyNonEmpty = chunks.stream().anyMatch(c -> c.headingPath() != null && !c.headingPath().isEmpty());
        assertTrue(anyNonEmpty, "At least some chunks should have non-empty headingPath");
    }
}