package com.winning.ihs.agentrt.rag.answer;

public record EvidenceSpan(
        String docId,
        int pageNo,
        String headingPath,
        String text,
        double score
) {}