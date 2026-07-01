package com.winning.ihs.agentrt.rag.api;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** API DTO 不可变性和默认值单测 */
class ApiDtoTest {

    @Test
    void ragQueryShouldBeImmutable() {
        RagQuery q = new RagQuery("test query", "scope", "coll", null, 10, 0.5, RetrieveMode.HYBRID);
        assertEquals("test query", q.query());
        assertEquals("scope", q.workspaceScope());
        assertEquals("coll", q.collection());
        assertEquals(10, q.topK());
        assertEquals(0.5, q.minScore());
        assertEquals(RetrieveMode.HYBRID, q.mode());
    }

    @Test
    void ingestOptionsDefault() {
        IngestOptions opts = IngestOptions.DEFAULT;
        assertTrue(opts.contextualEnabled());
        assertTrue(opts.allowOverwrite());
    }

    @Test
    void ragHealthCanRetrieve() {
        // embedding + vector 都就绪 → 可检索
        RagHealth health = new RagHealth(true, true, true, false, "test");
        assertTrue(health.canRetrieve());

        // 仅 BM25 就绪 → 可检索（降级）
        RagHealth fallback = new RagHealth(false, false, true, false, "test");
        assertTrue(fallback.canRetrieve());

        // 全不可用 → 不可检索
        RagHealth none = new RagHealth(false, false, false, false, "test");
        assertFalse(none.canRetrieve());
    }

    @Test
    void deleteRequest() {
        DeleteRequest req = new DeleteRequest("doc123", "default", "scope1");
        assertEquals("doc123", req.docId());
        assertEquals("default", req.collection());
        assertEquals("scope1", req.workspaceScope());
    }
}
