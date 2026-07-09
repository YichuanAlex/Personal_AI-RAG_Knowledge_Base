package com.winning.ihs.agentrt.rag.retrieve;

public record EvidenceOptions(
    int topK,
    int maxPerPassage,
    double minScore
) {
    public static final EvidenceOptions DEFAULT = new EvidenceOptions(10, 3, 0.0);

    public EvidenceOptions {
        if (topK < 1) throw new IllegalArgumentException("topK must be >= 1");
        if (maxPerPassage < 1) throw new IllegalArgumentException("maxPerPassage must be >= 1");
    }
}