package com.winning.ihs.agentrt.rag.api;

import java.util.List;

public record EvidenceSelection(
        String passageId,
        String docId,
        String content,
        Double relevanceScore,
        List<String> sentences
) {}