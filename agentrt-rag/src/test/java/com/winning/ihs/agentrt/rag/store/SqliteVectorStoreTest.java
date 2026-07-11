package com.winning.ihs.agentrt.rag.store;

import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.spi.ScoredRecord;
import com.winning.ihs.agentrt.rag.spi.VectorRecord;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SqliteVectorStoreTest {

    private SqliteVectorStore newStore() {
        RagProperties p = new RagProperties();
        p.getStore().setSqlitePath(System.getProperty("java.io.tmpdir") + "/rag-test-" + System.nanoTime() + ".db");
        return new SqliteVectorStore(p);
    }

    private VectorRecord rec(String id, String docId, float[] emb) {
        return new VectorRecord(id, docId, "default", "scopeA", 0,
                "content-" + id, null, emb, 0, Map.of(), null, null, "title", "tokens");
    }

    @Test
    void shouldUpsertAndSearchByCosine() {
        var s = newStore();
        s.ensureSchema(4);
        s.upsert(List.of(
                rec("c1", "d1", new float[]{1, 0, 0, 0}),
                rec("c2", "d1", new float[]{0, 1, 0, 0})
        ));

        List<ScoredRecord> r = s.search(new float[]{1, 0, 0, 0}, 5, Map.of(), "scopeA", "default");
        assertEquals(2, r.size(), "应返回两条");
        assertEquals("c1", r.get(0).id(), "余弦最相似应排第一");
        assertTrue(r.get(0).score() > r.get(1).score(), "c1 分数应高于 c2");
        assertEquals(1.0, r.get(0).score(), 1e-6, "完全同向 cosine=1.0");

        List<ScoredRecord> r2 = s.search(new float[]{0, 1, 0, 0}, 5, Map.of(), "scopeA", "default");
        assertEquals("c2", r2.get(0).id());
    }

    @Test
    void shouldRespectScopeFilter() {
        var s = newStore();
        s.ensureSchema(4);
        s.upsert(List.of(
                rec("x1", "dx", new float[]{1, 0, 0, 0}),
                new VectorRecord("y1", "dy", "default", "otherScope", 0,
                        "content-y", null, new float[]{1, 0, 0, 0}, 0, Map.of(), null, null, "title", "tokens")
        ));
        List<ScoredRecord> r = s.search(new float[]{1, 0, 0, 0}, 5, Map.of(), "scopeA", "default");
        assertEquals(1, r.size());
        assertEquals("x1", r.get(0).id());
    }

    @Test
    void shouldDeleteByDoc() {
        var s = newStore();
        s.ensureSchema(4);
        s.upsert(List.of(rec("c1", "d1", new float[]{1, 0, 0, 0})));
        int n = s.deleteByDoc("d1", "scopeA", "default");
        assertEquals(1, n);
        assertTrue(s.search(new float[]{1, 0, 0, 0}, 5, Map.of(), "scopeA", "default").isEmpty());
    }
}
