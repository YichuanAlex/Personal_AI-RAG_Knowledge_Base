package com.winning.ihs.agentrt.rag.eval.golden;

import java.util.List;
import java.util.Set;

public record RetrievalGoldenCase(
    String queryId,
    String query,
    QueryType queryType,
    Difficulty difficulty,
    boolean answerable,
    String expectedFact,
    List<String> relevantDocumentIds,
    List<Integer> relevantPages,
    List<String> relevantRegionIds,
    List<String> relevantSourceSpans,
    List<Qrel> qrels,
    List<String> hardNegativeEvidenceIds,
    String reviewStatus,
    List<String> tags,
    String source,
    String provenance,
    List<PoolCandidate> pool
) {
    public static final Set<String> KNOWN_TAGS = Set.of(
        "LEXICAL_EXACT",
        "TABLE_EVIDENCE",
        "OCR_SENSITIVE",
        "S2B_REQUIRED",
        "QUERY_TYPO"
    );

    public static final Set<String> KNOWN_SOURCES = Set.of("human", "llm", "pooled");

    public RetrievalGoldenCase {
        tags = tags == null ? List.of() : List.copyOf(tags);
        pool = pool == null ? List.of() : List.copyOf(pool);
        hardNegativeEvidenceIds = hardNegativeEvidenceIds == null
            ? List.of() : hardNegativeEvidenceIds;
        relevantDocumentIds = relevantDocumentIds == null ? List.of() : relevantDocumentIds;
        relevantPages = relevantPages == null ? List.of() : relevantPages;
        relevantRegionIds = relevantRegionIds == null ? List.of() : relevantRegionIds;
        relevantSourceSpans = relevantSourceSpans == null ? List.of() : relevantSourceSpans;
        qrels = qrels == null ? List.of() : qrels;
        ReviewStatus.validate(reviewStatus);
        for (var t : tags) {
            if (!KNOWN_TAGS.contains(t)) {
                throw new IllegalArgumentException(
                    "unknown tag '" + t + "' in query " + queryId + ", allowed=" + KNOWN_TAGS);
            }
        }
        if (source != null && !source.isBlank() && !KNOWN_SOURCES.contains(source)) {
            throw new IllegalArgumentException(
                "invalid source '" + source + "' in query " + queryId + ", allowed=" + KNOWN_SOURCES);
        }
        if (reviewStatus != null && reviewStatus.equals(ReviewStatus.HUMAN_REVIEWED.name())
            && (pool.isEmpty() || pool.stream().noneMatch(p -> "human".equals(p.judgedBy())))) {
            throw new IllegalArgumentException(
                "HUMAN_REVIEWED requires non-empty pool with at least one human-judged candidate in query "
                    + queryId);
        }
    }

    public enum QueryType {
        FACT_LOOKUP,
        PARAPHRASE,
        TERMINOLOGY,
        LIST,
        COMPARISON,
        MULTI_EVIDENCE,
        HARD_NEGATIVE,
        UNANSWERABLE,
        CROSS_SECTION,
        NUMERIC,
        ABBREVIATION
    }

    public enum Difficulty {
        SIMPLE,
        MEDIUM,
        HARD
    }

    public enum ReviewStatus {
        DRAFT,
        AUTO_VALIDATED,
        NEED_HUMAN_REVIEW,
        HUMAN_REVIEWED,
        REJECTED;

        public static void validate(String value) {
            if (value == null) {
                throw new IllegalArgumentException("reviewStatus must not be null");
            }
            try {
                valueOf(value);
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException(
                    "invalid reviewStatus '" + value + "', allowed=" + Set.of(values()));
            }
        }
    }

    public record PoolCandidate(
        String evidenceId,
        int grade,
        String judgedBy
    ) {
        public PoolCandidate {
            if (grade < 0 || grade > 3) {
                throw new IllegalArgumentException(
                    "pool grade must be 0-3, got " + grade);
            }
            if (judgedBy == null || judgedBy.isBlank()) {
                throw new IllegalArgumentException("pool judgedBy must not be blank");
            }
        }
    }
}
