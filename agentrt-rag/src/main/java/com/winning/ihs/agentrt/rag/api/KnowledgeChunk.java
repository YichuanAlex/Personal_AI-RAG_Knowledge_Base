package com.winning.ihs.agentrt.rag.api;

public record KnowledgeChunk(
        int seq,
        String content,
        String contextPrefix,
        int tokenCount
) {}
