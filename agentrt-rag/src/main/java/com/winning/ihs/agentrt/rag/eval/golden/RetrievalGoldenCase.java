package com.winning.ihs.agentrt.rag.eval.golden;

import java.util.List;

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
    String reviewStatus
) {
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
        NUMERIC
    }

    public enum Difficulty {
        SIMPLE,
        MEDIUM,
        HARD
    }
}