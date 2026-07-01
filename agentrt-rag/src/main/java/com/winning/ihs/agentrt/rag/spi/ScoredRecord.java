package com.winning.ihs.agentrt.rag.spi;

import java.util.Map;

/**
 * 检索打分的记录。
 */
public record ScoredRecord(
        String id,
        String docId,
        String content,
        double score,
        Map<String, String> metadata,
        String sourceUri
) {}
