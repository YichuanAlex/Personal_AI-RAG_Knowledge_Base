package com.winning.ihs.agentrt.rag.retrieve;

import com.winning.ihs.agentrt.rag.api.KnowledgePassage;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class DiversityPoolerTest {

    @Test
    void shouldKeepFirstTwoFromSameParent() {
        var p1 = passage("id1", "doc1", 0.9, Map.of("parentChunkId", "parentA"));
        var p2 = passage("id2", "doc1", 0.8, Map.of("parentChunkId", "parentA"));
        var p3 = passage("id3", "doc1", 0.7, Map.of("parentChunkId", "parentA"));
        var pooler = new DiversityPooler();
        List<KnowledgePassage> result = pooler.pool(List.of(p1, p2, p3), DiversityOptions.DEFAULT);
        assertEquals(3, result.size(), "default hardCap=false: overflow appended");
        assertEquals("id1", result.get(0).id());
        assertEquals("id2", result.get(1).id());
        assertEquals("id3", result.get(2).id(), "3rd demoted but kept");
    }

    @Test
    void shouldDropOverflowWhenHardCap() {
        var p1 = passage("a1", "docX", 0.9, Map.of("parentChunkId", "grp1"));
        var p2 = passage("a2", "docX", 0.8, Map.of("parentChunkId", "grp1"));
        var p3 = passage("a3", "docX", 0.7, Map.of("parentChunkId", "grp1"));
        var opts = new DiversityOptions(2, true);
        var pooler = new DiversityPooler();
        List<KnowledgePassage> result = pooler.pool(List.of(p1, p2, p3), opts);
        assertEquals(2, result.size(), "hardCap=true: overflow dropped");
        assertTrue(result.stream().noneMatch(p -> p.id().equals("a3")));
    }

    @Test
    void shouldGroupByPageNoWhenNoParentChunkId() {
        var p1 = passage("id1", "docP", 0.9, Map.of("pageNo", "1"));
        var p2 = passage("id2", "docP", 0.8, Map.of("pageNo", "1"));
        var p3 = passage("id3", "docP", 0.7, Map.of("pageNo", "2"));
        var p4 = passage("id4", "docP", 0.6, Map.of("pageNo", "1"));
        var pooler = new DiversityPooler();
        List<KnowledgePassage> result = pooler.pool(List.of(p1, p2, p3, p4), DiversityOptions.DEFAULT);
        assertEquals(4, result.size(), "overflow appended by default");
        // page1 keeps first 2, p4 pushed after p3
        assertEquals("id1", result.get(0).id());
        assertEquals("id2", result.get(1).id());
        assertEquals("id3", result.get(2).id());
        assertEquals("id4", result.get(3).id());
    }

    @Test
    void shouldGroupByDocIdWhenNoMetadata() {
        var p1 = passage("d1a", "docD", 0.9, Map.of());
        var p2 = passage("d1b", "docD", 0.8, Map.of());
        var p3 = passage("d1c", "docD", 0.7, Map.of());
        var p4 = passage("d1d", "docD", 0.6, Map.of());
        var pooler = new DiversityPooler();
        List<KnowledgePassage> result = pooler.pool(List.of(p1, p2, p3, p4), DiversityOptions.DEFAULT);
        assertEquals(4, result.size());
        assertEquals("d1a", result.get(0).id());
        assertEquals("d1b", result.get(1).id());
        assertEquals("d1c", result.get(2).id());
        assertEquals("d1d", result.get(3).id());
    }

    @Test
    void shouldHandleNullMetadataGracefully() {
        var p1 = passage("n1", "docN", 0.9, null);
        var p2 = passage("n2", "docN", 0.8, null);
        var pooler = new DiversityPooler();
        List<KnowledgePassage> result = pooler.pool(List.of(p1, p2), DiversityOptions.DEFAULT);
        assertEquals(2, result.size());
    }

    @Test
    void shouldHandleEmptyList() {
        var pooler = new DiversityPooler();
        assertTrue(pooler.pool(List.of(), DiversityOptions.DEFAULT).isEmpty());
    }

    @Test
    void shouldHandleNullList() {
        var pooler = new DiversityPooler();
        assertTrue(pooler.pool(null, DiversityOptions.DEFAULT).isEmpty());
    }

    @Test
    void shouldKeepOrderWithinGroup() {
        var p1 = passage("z1", "docZ", 0.95, Map.of("parentChunkId", "PX"));
        var p2 = passage("z2", "docZ", 0.85, Map.of("parentChunkId", "PX"));
        var pooler = new DiversityPooler();
        List<KnowledgePassage> result = pooler.pool(List.of(p1, p2), DiversityOptions.DEFAULT);
        assertEquals(2, result.size());
        assertTrue(result.get(0).score() >= result.get(1).score());
    }

    @Test
    void groupKeyShouldUseParentChunkIdFirst() {
        String key = DiversityPooler.groupKey(passage("x", "d", 0.5, Map.of("parentChunkId", "P1")));
        assertTrue(key.startsWith("parent:"));
    }

    @Test
    void groupKeyShouldUsePageNoWhenNoParent() {
        String key = DiversityPooler.groupKey(passage("x", "d", 0.5, Map.of("pageNo", "3")));
        assertTrue(key.startsWith("page:"));
    }

    @Test
    void groupKeyShouldFallbackToDocId() {
        String key = DiversityPooler.groupKey(passage("x", "fallbackDoc", 0.5, null));
        assertEquals("doc:fallbackDoc", key);
    }

    private static KnowledgePassage passage(String id, String docId, double score, Map<String, String> meta) {
        return new KnowledgePassage(id, docId, "content-" + id, score, meta, "/src/" + id);
    }
}