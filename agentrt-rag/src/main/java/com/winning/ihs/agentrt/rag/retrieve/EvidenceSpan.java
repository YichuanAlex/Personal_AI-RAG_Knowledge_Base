package com.winning.ihs.agentrt.rag.retrieve;

public record EvidenceSpan(
    String passageId,
    String docId,
    int pageNo,
    String headingPath,
    String text,
    double score,
    int startOffset,
    int endOffset
) {}