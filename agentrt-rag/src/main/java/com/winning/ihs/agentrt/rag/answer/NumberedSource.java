package com.winning.ihs.agentrt.rag.answer;

public record NumberedSource(
        int index,
        String docId,
        int pageNo,
        String headingPath,
        String text
) {}