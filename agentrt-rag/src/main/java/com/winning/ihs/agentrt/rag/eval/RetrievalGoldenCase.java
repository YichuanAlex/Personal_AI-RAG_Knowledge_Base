package com.winning.ihs.agentrt.rag.eval;

import java.util.List;

public record RetrievalGoldenCase(
    String queryId,
    String query,
    String category,
    String difficulty,
    String docCategory,
    List<Qrel> qrels,
    List<String> expectedFragments,
    boolean requiresMultipleEvidence,
    boolean unanswerable
) {
    public static RetrievalGoldenCase answerable(
        String id, String q, String cat, String diff, String dcat,
        List<Qrel> qrels, List<String> fragments
    ) {
        return new RetrievalGoldenCase(id, q, cat, diff, dcat, qrels, fragments, false, false);
    }

    public static RetrievalGoldenCase multiEvidence(
        String id, String q, String cat, String diff, String dcat,
        List<Qrel> qrels, List<String> fragments
    ) {
        return new RetrievalGoldenCase(id, q, cat, diff, dcat, qrels, fragments, true, false);
    }

    public static RetrievalGoldenCase unanswerable(
        String id, String q, List<Qrel> qrels
    ) {
        return new RetrievalGoldenCase(id, q, "cat3", "negative", "none", qrels, List.of(), false, true);
    }
}