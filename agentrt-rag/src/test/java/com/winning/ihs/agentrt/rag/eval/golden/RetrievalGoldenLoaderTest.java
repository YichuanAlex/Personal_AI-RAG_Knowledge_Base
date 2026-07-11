package com.winning.ihs.agentrt.rag.eval.golden;

import com.winning.ihs.agentrt.rag.eval.Qrel;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static com.winning.ihs.agentrt.rag.eval.golden.RetrievalGoldenCase.QueryType.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 验收 Retrieval Golden（真实已入库语料）。
 *
 * 数据源：golden/retrieval/retrieval-golden.jsonl + retrieval-qrels.jsonl
 * 由真实 docId/chunkId 生成（corpus = agentrt_knowledge_chunk，doc_id 形如 ui-xxxxxxxx）。
 * 全部 reviewStatus=DRAFT，待人工终审。
 */
@Tag("eval")
class RetrievalGoldenLoaderTest {

    private static final Logger log = LoggerFactory.getLogger(RetrievalGoldenLoaderTest.class);

    private static final Path GOLDEN_DIR = Path.of("golden", "retrieval");
    private static final Path GOLDEN_JSONL = GOLDEN_DIR.resolve("retrieval-golden.jsonl");
    private static final Path QRELS_JSONL = GOLDEN_DIR.resolve("retrieval-qrels.jsonl");

    private static final Pattern REAL_DOC = Pattern.compile("^ui-[0-9a-f]+$");
    private static final Pattern REAL_CHUNK = Pattern.compile("^ui-[0-9a-f]+#\\d+$");

    private List<RetrievalGoldenCase> load() throws IOException {
        assertTrue(Files.exists(GOLDEN_JSONL), "missing " + GOLDEN_JSONL);
        return RetrievalGoldenLoader.readGoldenCases(GOLDEN_JSONL);
    }

    @Test
    void loadsWithoutError() throws IOException {
        var cases = load();
        assertFalse(cases.isEmpty());
        log.info("loaded {} golden cases", cases.size());
    }

    @Test
    void meetsMinimumCount() throws IOException {
        var cases = load();
        assertTrue(cases.size() >= 30, "cases=" + cases.size() + " < 30");
    }

    @Test
    void reviewStatusAreAllValid() throws IOException {
        var cases = load();
        for (var c : cases) {
            assertDoesNotThrow(() -> RetrievalGoldenCase.ReviewStatus.valueOf(c.reviewStatus()),
                    "reviewStatus must be a legal enum value, got " + c.reviewStatus()
                            + " in " + c.queryId());
        }
    }

    @Test
    void legacyReviewedMigrated() throws IOException {
        var cases = load();
        assertTrue(cases.stream().noneMatch(c -> "REVIEWED".equals(c.reviewStatus())),
                "loader must migrate legacy REVIEWED; none should remain");
    }

    @Test
    void gradedValuesCorrect() throws IOException {
        var cases = load();
        for (var c : cases) {
            for (var q : c.qrels()) {
                assertNotNull(q.grade(), "null grade in " + c.queryId());
                int v = q.grade().value();
                assertTrue(v >= 0 && v <= 3, "grade out of range: " + v + " in " + c.queryId());
                // evidenceId must be a real chunk id (docId#seq)
                assertTrue(REAL_CHUNK.matcher(q.evidenceId()).matches(),
                        "qrel evidenceId not a real chunkId: " + q.evidenceId() + " in " + c.queryId());
            }
        }
    }

    @Test
    void tagsWhitelisted() throws IOException {
        var cases = load();
        for (var c : cases) {
            for (var t : c.tags()) {
                assertTrue(RetrievalGoldenCase.KNOWN_TAGS.contains(t),
                        "tag '" + t + "' not in whitelist " + RetrievalGoldenCase.KNOWN_TAGS
                                + " in " + c.queryId());
            }
        }
    }

    @Test
    void sourceValid() throws IOException {
        var cases = load();
        for (var c : cases) {
            var s = c.source();
            if (s == null || s.isBlank()) continue;
            assertTrue(RetrievalGoldenCase.KNOWN_SOURCES.contains(s),
                    "source '" + s + "' not in " + RetrievalGoldenCase.KNOWN_SOURCES
                            + " in " + c.queryId());
        }
    }

    @Test
    void poolGradeInRange() throws IOException {
        var cases = load();
        for (var c : cases) {
            for (var p : c.pool()) {
                int g = p.grade();
                assertTrue(g >= 0 && g <= 3, "pool grade out of [0,3]: " + g + " in " + c.queryId());
            }
        }
    }

    @Test
    void humanReviewedRequiresHumanPool() throws IOException {
        var cases = load();
        for (var c : cases) {
            if (!RetrievalGoldenCase.ReviewStatus.HUMAN_REVIEWED.name().equals(c.reviewStatus())) {
                continue;
            }
            assertFalse(c.pool().isEmpty(), c.queryId() + " HUMAN_REVIEWED must have non-empty pool");
            assertTrue(c.pool().stream().anyMatch(p -> "human".equals(p.judgedBy())),
                    c.queryId() + " HUMAN_REVIEWED must contain a pool candidate judged by human");
        }
    }

    @Test
    void agentMustNotSelfAssignHumanReviewed() throws IOException {
        assertThrows(IllegalArgumentException.class, () -> new RetrievalGoldenCase(
                "RG-AGENT-BAD", "agent fabricated query", FACT_LOOKUP,
                RetrievalGoldenCase.Difficulty.SIMPLE, true, "x",
                List.of("ui-00000000"), List.of(), List.of(), List.of(),
                List.of(), List.of(),
                RetrievalGoldenCase.ReviewStatus.HUMAN_REVIEWED.name(),
                List.of(), "llm", "agent",
                List.of(new RetrievalGoldenCase.PoolCandidate("ui-00000000#1", 3, "agent"))),
                "agent output must not be able to set HUMAN_REVIEWED without a human-judged pool");
    }

    @Test
    void coversRequiredQueryTypes() throws IOException {
        var cases = load();
        var present = cases.stream().map(RetrievalGoldenCase::queryType).collect(Collectors.toSet());
        var required = Set.of(FACT_LOOKUP, PARAPHRASE, TERMINOLOGY, LIST, COMPARISON,
                MULTI_EVIDENCE, HARD_NEGATIVE, UNANSWERABLE);
        var missing = new HashSet<>(required);
        missing.removeAll(present);
        assertTrue(missing.isEmpty(), "missing required query types: " + missing);
    }

    @Test
    void highValueQueriesHaveHardNegatives() throws IOException {
        var cases = load();
        long withHardNeg = cases.stream().filter(c -> !c.hardNegativeEvidenceIds().isEmpty()).count();
        assertTrue(withHardNeg >= 3, "need >=3 cases with hardNegativeEvidenceIds, got " + withHardNeg);
        for (var c : cases) {
            for (var h : c.hardNegativeEvidenceIds()) {
                assertTrue(REAL_CHUNK.matcher(h).matches(),
                        "hardNegativeEvidenceId not a real chunkId: " + h + " in " + c.queryId());
            }
        }
    }

    @Test
    void relevantIdsAreReal() throws IOException {
        var cases = load();
        for (var c : cases) {
            for (var d : c.relevantDocumentIds()) {
                assertTrue(REAL_DOC.matcher(d).matches(),
                        "relevantDocumentId not a real docId: " + d + " in " + c.queryId());
            }
        }
    }

    @Test
    void unanswerableHaveNoQrels() throws IOException {
        var cases = load();
        for (var c : cases) {
            if (!c.answerable()) {
                assertTrue(c.qrels().isEmpty(), c.queryId() + " unanswerable must have empty qrels");
                assertTrue(c.relevantDocumentIds().isEmpty(),
                        c.queryId() + " unanswerable must have empty relevantDocumentIds");
            } else {
                assertFalse(c.qrels().isEmpty(), c.queryId() + " answerable must have qrels");
            }
        }
    }

    @Test
    void roundtrip() throws IOException {
        var cases = load();
        var tmp = Files.createTempFile("retrieval-golden", ".jsonl");
        try {
            RetrievalGoldenLoader.writeGoldenCases(tmp, cases);
            var reloaded = RetrievalGoldenLoader.readGoldenCases(tmp);
            assertEquals(cases.size(), reloaded.size());
            for (int i = 0; i < cases.size(); i++) {
                assertEquals(cases.get(i).queryId(), reloaded.get(i).queryId());
                assertEquals(cases.get(i).queryType(), reloaded.get(i).queryType());
                assertEquals(cases.get(i).qrels().size(), reloaded.get(i).qrels().size());
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    @Test
    void qrelsFileConsistent() throws IOException {
        var cases = load();
        assertTrue(Files.exists(QRELS_JSONL), "missing " + QRELS_JSONL);
        var qrelEntries = RetrievalGoldenLoader.readQrels(QRELS_JSONL);

        Map<String, Integer> expected = new HashMap<>();
        for (var c : cases) {
            for (var q : c.qrels()) {
                expected.put(c.queryId() + "|" + q.evidenceId(), q.grade().value());
            }
        }
        Map<String, Integer> actual = qrelEntries.stream()
                .collect(Collectors.toMap(
                        e -> e.queryId() + "|" + e.evidenceId(),
                        RetrievalGoldenLoader.QrelEntry::grade, (a, b) -> a));
        assertEquals(expected, actual, "qrels file must equal golden qrels (keyed by query+evidence)");
    }

    @Test
    void writeQrelsRoundtrip() throws IOException {
        var cases = load();
        var entries = cases.stream()
                .flatMap(c -> c.qrels().stream()
                        .map(q -> new RetrievalGoldenLoader.QrelEntry(c.queryId(), q.evidenceId(), q.grade().value())))
                .toList();
        var tmp = Files.createTempFile("retrieval-qrels", ".jsonl");
        try {
            RetrievalGoldenLoader.writeQrels(tmp, entries);
            var loaded = RetrievalGoldenLoader.readQrels(tmp);
            assertEquals(entries.size(), loaded.size());
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    @Test
    void stats() {
        try {
            var cases = load();
            var byType = cases.stream().collect(Collectors.groupingBy(RetrievalGoldenCase::queryType, Collectors.counting()));
            var byDifficulty = cases.stream().collect(Collectors.groupingBy(RetrievalGoldenCase::difficulty, Collectors.counting()));
            var withHardNeg = cases.stream().filter(c -> !c.hardNegativeEvidenceIds().isEmpty()).count();
            var totalQrels = cases.stream().mapToInt(c -> c.qrels().size()).sum();
            log.info("=== Retrieval Golden (real corpus) ===");
            log.info("Total: {}", cases.size());
            log.info("Answerable: {} | Unanswerable: {}",
                    cases.stream().filter(RetrievalGoldenCase::answerable).count(),
                    cases.stream().filter(c -> !c.answerable()).count());
            log.info("Total qrels: {}", totalQrels);
            log.info("With hardNegativeEvidenceIds: {}", withHardNeg);
            log.info("By difficulty: {}", byDifficulty);
            log.info("By queryType: {}", byType);
            log.info("All reviewStatus=DRAFT: {}", cases.stream().allMatch(c -> "DRAFT".equals(c.reviewStatus())));
        } catch (IOException e) {
            fail(e);
        }
    }
}
