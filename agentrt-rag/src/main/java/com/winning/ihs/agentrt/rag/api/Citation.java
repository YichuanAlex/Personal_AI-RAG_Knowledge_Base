package com.winning.ihs.agentrt.rag.api;

public record Citation(
        String passageId,
        String docId,
        String text,
        String sourceUri
) {}