package com.winning.ihs.agentrt.rag.api;

import java.util.Map;

/**
 * 检索返回的知识片段。
 */
public record KnowledgePassage(
        String id,
        String docId,
        String content,
        double score,
        Map<String, String> metadata,
        String sourceUri                 // 溯源：原始文档定位
) {}
