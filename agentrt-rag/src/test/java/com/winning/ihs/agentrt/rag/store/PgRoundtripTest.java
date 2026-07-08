package com.winning.ihs.agentrt.rag.store;

import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.spi.VectorRecord;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.*;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * PG roundtrip test for hierarchical provenance columns.
 * 需要本地 Postgres: localhost:5435/agentrt (agserver/agserver123)。
 *
 * <p>注意: upsertChunk 计算 id = docId + "#" + seq, 所以 set id 时传 docId+"#"+seq 格式。</p>
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PgRoundtripTest {

    private static PgVectorStore store;
    private static String testDocId;
    private static final String COLLECTION = "default";
    private static final String SCOPE = "";

    @BeforeAll
    static void setup() {
        RagProperties p = new RagProperties();
        p.getEmbedding().setDimension(4);

        var ds = new HikariDataSource();
        ds.setJdbcUrl("jdbc:postgresql://localhost:5435/agentrt?ssl=false&sslmode=disable");
        ds.setUsername("agserver");
        ds.setPassword("agserver123");
        ds.setPoolName("test-pool");
        ds.setMinimumIdle(1);
        ds.setMaximumPoolSize(2);

        store = new PgVectorStore(p, ds);
        testDocId = "test-roundtrip-" + System.currentTimeMillis();
    }

    @Test @Order(1)
    void schemaShouldCreateHierarchicalColumns() {
        store.ensureSchema(4);
        VectorRecord v = store.getChunkById("nonexistent", SCOPE, COLLECTION);
        assertNull(v, "getChunkById on nonexistent should return null without error");
    }

    @Test @Order(2)
    void upsertAndReadBackHierarchicalFields() {
        // upsertChunk computes id = docId + "#" + seq
        int parentSeq = 0;
        int childSeq = 1;
        String parentId = testDocId + "#" + parentSeq;
        String childId = testDocId + "#" + childSeq;

        // Upsert parent with hierarchical fields
        VectorRecord parent = new VectorRecord(
                parentId, testDocId, COLLECTION, SCOPE, parentSeq,
                "parent content", null, null, 0,
                Map.of("key", "val"), "http://test", "hash123",
                "Test Title", "",
                null, "[\"chunk_child\"]", 0, "[\"section 1\"]",
                1, "[\"region1\"]", "[0,0,100,100]", null
        );
        store.upsert(List.of(parent));
        System.out.println("Upserted parent: id=" + parentId + " docId=" + testDocId + " seq=" + parentSeq);

        // Upsert child with hierarchical fields
        VectorRecord child = new VectorRecord(
                childId, testDocId, COLLECTION, SCOPE, childSeq,
                "child content", null, null, 0,
                Map.of(), "http://test", "hash456",
                "Test Title", "",
                parentId, null, 1, "[\"section 1\", \"subsection\"]",
                1, "[\"region2\"]", null, null
        );
        store.upsert(List.of(child));
        System.out.println("Upserted child: id=" + childId + " parentId=" + parentId);

        // Roundtrip 1: read child by parentId
        List<VectorRecord> children = store.getChildrenByParentId(parentId, SCOPE, COLLECTION);
        assertFalse(children.isEmpty(), "getChildrenByParentId should return child");
        VectorRecord foundChild = children.get(0);
        assertEquals(parentId, foundChild.parentChunkId(), "parentChunkId roundtrip");
        assertEquals(Integer.valueOf(1), foundChild.chunkLevel(), "chunkLevel roundtrip");
        assertNotNull(foundChild.headingPath(), "headingPath should not be null");
        assertTrue(foundChild.headingPath().contains("subsection"), "headingPath should contain subsection");

        // Roundtrip 2: read parent by ID
        VectorRecord foundParent = store.getChunkById(parentId, SCOPE, COLLECTION);
        assertNotNull(foundParent, "getChunkById should return parent; id=" + parentId);
        assertEquals("parent content", foundParent.content(), "content roundtrip");
        assertNotNull(foundParent.childrenChunkIds(), "childrenIds should be stored");
        assertTrue(foundParent.childrenChunkIds().contains("chunk_child"), "childrenIds should contain child key");
        assertEquals(Integer.valueOf(1), foundParent.pageNo(), "page_no roundtrip");
        assertNotNull(foundParent.regionIds(), "region_ids should not be null");
        assertNotNull(foundParent.bbox(), "bbox should not be null");

        // Cleanup
        store.deleteByDoc(testDocId, SCOPE, COLLECTION);
        System.out.println("Cleaned up doc: " + testDocId);
    }
}