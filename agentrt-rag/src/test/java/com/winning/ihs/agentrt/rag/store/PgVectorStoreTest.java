package com.winning.ihs.agentrt.rag.store;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** PgVectorStore 工具方法单测 */
class PgVectorStoreTest {

    @Test
    void shouldSerializeEmptyVector() {
        assertEquals("[]", PgVectorStore.vecStr(new float[0]));
    }

    @Test
    void shouldSerializeSingleElement() {
        assertEquals("[0.5]", PgVectorStore.vecStr(new float[]{0.5f}));
    }

    @Test
    void shouldSerializeMultipleElements() {
        assertEquals("[0.1,0.2,0.3]",
                PgVectorStore.vecStr(new float[]{0.1f, 0.2f, 0.3f}));
    }

    @Test
    void shouldHashContentConsistently() {
        String hash1 = PgVectorStore.hashContent("hello world");
        String hash2 = PgVectorStore.hashContent("hello world");
        assertEquals(hash1, hash2, "相同内容应有相同哈希");
    }

    @Test
    void shouldHashDifferentContentDifferently() {
        String hash1 = PgVectorStore.hashContent("hello world");
        String hash2 = PgVectorStore.hashContent("hello world!");
        assertNotEquals(hash1, hash2, "不同内容应有不同哈希");
    }

    @Test
    void shouldHashEmptyContent() {
        String hash = PgVectorStore.hashContent("");
        assertNotNull(hash);
        assertFalse(hash.isEmpty());
    }
}
