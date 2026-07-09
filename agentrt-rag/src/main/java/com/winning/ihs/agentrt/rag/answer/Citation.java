package com.winning.ihs.agentrt.rag.answer;

public record Citation(
        int sourceIndex,
        String docId,
        int pageNo,
        String headingPath
) {}