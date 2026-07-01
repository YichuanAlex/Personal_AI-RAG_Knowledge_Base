package com.winning.ihs.agentrt.rag.spi;

import java.util.Map;

/**
 * 向量库记录。
 */
public record VectorRecord(
        String id,
        String docId,
        String collection,
        String workspaceScope,
        int seq,
        String content,
        String contextPrefix,
        float[] embedding,
        int tokenCount,
        Map<String, String> metadata,
        String sourceUri,
        String contentHash,
        String title,                 // doc 级标题（每个 chunk 携带相同值）
        String tokens                 // jieba 分词结果（空格分隔），用于中文 BM25 全文检索
) {}
