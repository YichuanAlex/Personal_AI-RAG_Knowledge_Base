package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.config.RagProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Mock Embedder 单测 */
class MockEmbedderTest {

    private MockEmbedder embedder;

    @BeforeEach
    void setUp() {
        RagProperties props = new RagProperties();
        props.getEmbedding().setDimension(1024);
        embedder = new MockEmbedder(props);
    }

    @Test
    void shouldProduceCorrectDimension() {
        float[] vec = embedder.embed("test");
        assertEquals(1024, vec.length);
        assertEquals(1024, embedder.dimension());
    }

    @Test
    void shouldBeDeterministic() {
        float[] v1 = embedder.embed("hello world");
        float[] v2 = embedder.embed("hello world");
        assertArrayEquals(v1, v2, 0.0001f, "相同文本应产生相同向量");
    }

    @Test
    void shouldProduceDifferentVectorsForDifferentTexts() {
        float[] v1 = embedder.embed("hello world");
        float[] v2 = embedder.embed("goodbye world");
        // 至少有一个维度不同
        boolean differs = false;
        for (int i = 0; i < v1.length; i++) {
            if (Math.abs(v1[i] - v2[i]) > 0.0001f) {
                differs = true;
                break;
            }
        }
        assertTrue(differs, "不同文本应产生不同向量");
    }

    @Test
    void shouldNormalizeBytesToRange() {
        float[] vec = embedder.embed("test");
        for (float v : vec) {
            assertTrue(v >= -1.0f && v <= 1.0f,
                    "向量值应在 [-1, 1] 范围内: " + v);
        }
    }

    @Test
    void shouldBatchEmbed() {
        List<String> texts = List.of("one", "two", "three");
        List<float[]> results = embedder.embedBatch(texts);
        assertEquals(3, results.size());
        for (float[] v : results) {
            assertEquals(1024, v.length);
        }
    }

    @Test
    void shouldReportCorrectModelId() {
        assertEquals("mock-sha256", embedder.modelId());
    }

    @Test
    void shouldHandleEmptyString() {
        float[] vec = embedder.embed("");
        assertEquals(1024, vec.length);
    }

    @Test
    void shouldHandleChineseText() {
        float[] vec = embedder.embed("这是一段中文测试文本。");
        assertEquals(1024, vec.length);
        for (float v : vec) {
            assertTrue(v >= -1.0f && v <= 1.0f);
        }
    }
}
