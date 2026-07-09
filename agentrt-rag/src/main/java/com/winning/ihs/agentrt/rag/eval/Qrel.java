package com.winning.ihs.agentrt.rag.eval;

public record Qrel(
    String docId,
    int relevance,
    String category,
    boolean hardNegative
) {
    public static final int IRRELEVANT = 0;
    public static final int MARGINAL = 1;
    public static final int RELEVANT = 2;
    public static final int DIRECT_GOLD_EVIDENCE = 3;

    public static final String CAT_DIRECT_GOLD = "DIRECT_GOLD_EVIDENCE";
    public static final String CAT_RELEVANT = "RELEVANT";
    public static final String CAT_MARGINAL = "MARGINAL";
    public static final String CAT_HARD_NEGATIVE = "HARD_NEGATIVE";
    public static final String CAT_UNANSWERABLE = "UNANSWERABLE";

    public Qrel {
        if (relevance < 0 || relevance > 3)
            throw new IllegalArgumentException("relevance must be 0-3, got " + relevance);
    }

    public static Qrel gold(String docId) {
        return new Qrel(docId, DIRECT_GOLD_EVIDENCE, CAT_DIRECT_GOLD, false);
    }

    public static Qrel relevant(String docId) {
        return new Qrel(docId, RELEVANT, CAT_RELEVANT, false);
    }

    public static Qrel marginal(String docId) {
        return new Qrel(docId, MARGINAL, CAT_MARGINAL, false);
    }

    public static Qrel hardNegative(String docId) {
        return new Qrel(docId, IRRELEVANT, CAT_HARD_NEGATIVE, true);
    }

    public static Qrel irrelevant(String docId) {
        return new Qrel(docId, IRRELEVANT, CAT_UNANSWERABLE, false);
    }
}