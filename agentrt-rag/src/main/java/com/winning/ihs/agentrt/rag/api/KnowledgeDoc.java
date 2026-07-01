package com.winning.ihs.agentrt.rag.api;

/**
 * 文档列表项 —— api 包新增，不动既有。
 */
public record KnowledgeDoc(
        String docId,
        String title,
        String collection,
        String workspaceScope,
        int chunkCount,
        String sourceUri,
        String summary,          // 首片段截断
        java.time.Instant createdAt,
        java.time.Instant updatedAt
) {}
