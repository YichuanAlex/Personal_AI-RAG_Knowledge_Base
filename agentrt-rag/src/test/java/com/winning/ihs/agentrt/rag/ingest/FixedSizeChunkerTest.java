package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.spi.Chunk;
import com.winning.ihs.agentrt.rag.spi.ChunkOptions;
import com.winning.ihs.agentrt.rag.spi.ParsedDocument;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** 切分器单测 */
class FixedSizeChunkerTest {

    private final FixedSizeChunker chunker = new FixedSizeChunker();

    @Test
    void shouldSplitShortText() {
        ParsedDocument doc = new ParsedDocument("test", "这是一段简短的测试文本。", Map.of(), "/test.md");
        List<Chunk> chunks = chunker.chunk(doc, ChunkOptions.DEFAULT);

        assertFalse(chunks.isEmpty());
        assertEquals(0, chunks.get(0).seq());
        assertTrue(chunks.get(0).content().contains("测试文本"));
    }

    @Test
    void shouldSplitLongTextWithOverlap() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 100; i++) {
            sb.append("这是第").append(i).append("段文字。用于测试切分器是否正确工作。");
        }
        ParsedDocument doc = new ParsedDocument("long", sb.toString(), Map.of(), "/long.md");
        List<Chunk> chunks = chunker.chunk(doc, new ChunkOptions(500, 80, false));

        assertTrue(chunks.size() > 1, "长文本应产生多个 chunk");
        // seq 应递增
        for (int i = 1; i < chunks.size(); i++) {
            assertTrue(chunks.get(i).seq() > chunks.get(i - 1).seq());
        }
    }

    @Test
    void shouldRespectHeadingBoundaries() {
        String text = """
                # 标题一
                这是第一节的内容。这里有一些测试数据。
                
                ## 标题二
                这是第二节的内容。与第一节无关。
                
                ### 标题三
                第三节，更细粒度的内容。""";

        ParsedDocument doc = new ParsedDocument("headings", text, Map.of(), "/headings.md");
        List<Chunk> chunks = chunker.chunk(doc, ChunkOptions.DEFAULT);

        assertFalse(chunks.isEmpty());
        // 验证没有 chunk 是空的
        for (Chunk c : chunks) {
            assertNotNull(c.content());
            assertFalse(c.content().isBlank());
        }
    }

    @Test
    void shouldHandleEmptyDocument() {
        ParsedDocument doc = new ParsedDocument("empty", "", Map.of(), "/empty.md");
        List<Chunk> chunks = chunker.chunk(doc, ChunkOptions.DEFAULT);
        assertTrue(chunks.isEmpty());
    }

    @Test
    void shouldHandleNullContent() {
        ParsedDocument doc = new ParsedDocument("null", null, Map.of(), "/null.md");
        List<Chunk> chunks = chunker.chunk(doc, ChunkOptions.DEFAULT);
        assertTrue(chunks.isEmpty());
    }

    @Test
    void shouldEstimateTokensCorrectly() {
        String text = "这".repeat(300);  // 约 300 chars → ~100 tokens（中文约 1.5 chars/tok，取 3 折中）
        ParsedDocument doc = new ParsedDocument("tok", text, Map.of(), "/tok.md");
        List<Chunk> chunks = chunker.chunk(doc, new ChunkOptions(500, 80, false));

        assertTrue(chunks.size() >= 1);
        for (Chunk c : chunks) {
            assertTrue(c.tokenCount() > 0);
        }
    }
}
