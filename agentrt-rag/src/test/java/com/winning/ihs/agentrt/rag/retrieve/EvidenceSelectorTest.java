package com.winning.ihs.agentrt.rag.retrieve;

import com.winning.ihs.agentrt.rag.api.KnowledgePassage;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class EvidenceSelectorTest {

    @Test
    void shouldSelectTopSentencesByBigramOverlap() {
        String query = "糖尿病 血糖 控制";
        var passages = List.of(
            passage("p1", "doc1",
                "患者糖尿病史十年。血糖控制尚可。", 0.9,
                Map.of("pageNo", "3", "headingPath", "病史")),
            passage("p2", "doc1",
                "今日血压正常。心率稳定。", 0.8,
                Map.of("pageNo", "4", "headingPath", "体检"))
        );
        var selector = new EvidenceSelector();
        List<EvidenceSpan> spans = selector.select(query, passages, EvidenceOptions.DEFAULT);
        assertFalse(spans.isEmpty());
        var top = spans.get(0);
        assertNotNull(top.passageId());
        assertNotNull(top.docId());
        assertTrue(top.score() > 0, "relevant sentence should score > 0");
        assertTrue(top.startOffset() >= 0);
        assertTrue(top.endOffset() > top.startOffset());
    }

    @Test
    void shouldScoreIrrelevantQueryLow() {
        String query = "abcxyz unrelated gibberish";
        var passages = List.of(
            passage("p1", "doc1",
                "糖尿病血糖控制胰岛素注射。", 0.9,
                Map.of("pageNo", "1"))
        );
        var selector = new EvidenceSelector();
        List<EvidenceSpan> spans = selector.select(query, passages, EvidenceOptions.DEFAULT);
        assertFalse(spans.isEmpty());
        for (EvidenceSpan s : spans) {
            assertTrue(s.score() < 0.3, "unrelated query should score low: " + s.score());
        }
    }

    @Test
    void shouldReturnEmptyForEmptyInputs() {
        var selector = new EvidenceSelector();
        assertTrue(selector.select("hello", List.of(), EvidenceOptions.DEFAULT).isEmpty());
        assertTrue(selector.select("", List.of(passage("p1", "d", "text", 0.5, null)), EvidenceOptions.DEFAULT).isEmpty());
        assertTrue(selector.select(null, List.of(passage("p2", "d", "text", 0.5, null)), EvidenceOptions.DEFAULT).isEmpty());
    }

    @Test
    void shouldRespectMaxPerPassage() {
        var passage = passage("p1", "doc1",
            "句子一。句子二。句子三。句子四。句子五。", 0.9, null);
        var opts = new EvidenceOptions(10, 2, 0.0);
        var selector = new EvidenceSelector();
        List<EvidenceSpan> spans = selector.select("句子", List.of(passage), opts);
        assertTrue(spans.size() <= 2, "maxPerPassage=2 should cap per-passage");
    }

    @Test
    void shouldRespectTopK() {
        var passages = List.of(
            passage("p1", "d", "A B C。", 0.9, null),
            passage("p2", "d", "D E F。", 0.8, null),
            passage("p3", "d", "G H I。", 0.7, null)
        );
        var opts = new EvidenceOptions(2, 1, 0.0);
        var selector = new EvidenceSelector();
        List<EvidenceSpan> spans = selector.select("A", passages, opts);
        assertTrue(spans.size() <= 2, "topK=2 should limit total");
    }

    @Test
    void shouldFilterByMinScore() {
        var p = passage("p1", "d",
            "完全无关内容这里。", 0.5, null);
        var opts = new EvidenceOptions(10, 5, 0.9);
        var selector = new EvidenceSelector();
        List<EvidenceSpan> spans = selector.select("糖尿病血糖", List.of(p), opts);
        assertTrue(spans.isEmpty(), "high minScore should filter low-scoring sentences");
    }

    @Test
    void bigramShouldProduceCorrectSet() {
        Set<String> bgs = EvidenceSelector.bigrams("ab");
        assertEquals(1, bgs.size());
        assertTrue(bgs.contains("ab"));
    }

    @Test
    void bigramShouldHandleShortStrings() {
        assertTrue(EvidenceSelector.bigrams("a").isEmpty());
        assertTrue(EvidenceSelector.bigrams("").isEmpty());
    }

    @Test
    void scoreShouldBeZeroForEmptySentence() {
        assertEquals(0, EvidenceSelector.score(Set.of("ab"), ""), 1e-9);
        assertEquals(0, EvidenceSelector.score(Set.of(), "hello"), 1e-9);
    }

    @Test
    void scoreShouldBeDiceCoefficient() {
        var qBigrams = EvidenceSelector.bigrams("血糖");
        double s = EvidenceSelector.score(qBigrams, "血糖");
        assertTrue(s > 0);
        // identical bigram sets → dice = 1.0
        assertTrue(s <= 1.0);
    }

    @Test
    void shouldHandlePassageWithNoMetadata() {
        var p = passage("p1", "docX", "糖尿病控制。", 0.9, null);
        var selector = new EvidenceSelector();
        List<EvidenceSpan> spans = selector.select("糖尿病", List.of(p), EvidenceOptions.DEFAULT);
        assertFalse(spans.isEmpty());
        assertEquals(0, spans.get(0).pageNo());
        assertEquals("", spans.get(0).headingPath());
    }

    @Test
    void shouldRetainSpanOffsetsRelativeToContent() {
        var p = passage("p1", "d",
            "先导内容。糖尿病血糖控制。后续内容。", 0.9,
            Map.of("pageNo", "2", "headingPath", "主诉"));
        var opts = new EvidenceOptions(10, 1, 0.0);
        var selector = new EvidenceSelector();
        List<EvidenceSpan> spans = selector.select("糖尿病血糖", List.of(p), opts);
        assertFalse(spans.isEmpty());
        var span = spans.get(0);
        assertEquals("p1", span.passageId());
        assertEquals("d", span.docId());
        assertEquals(2, span.pageNo());
        assertEquals("主诉", span.headingPath());
        assertTrue(span.startOffset() >= 0);
        assertTrue(span.endOffset() > span.startOffset());
        // verify the extracted text matches span
        String extracted = p.content().substring(span.startOffset(), span.endOffset());
        assertEquals(span.text(), extracted);
    }

    private static KnowledgePassage passage(String id, String docId, String content, double score, Map<String, String> meta) {
        return new KnowledgePassage(id, docId, content, score, meta, "/src/" + id);
    }
}