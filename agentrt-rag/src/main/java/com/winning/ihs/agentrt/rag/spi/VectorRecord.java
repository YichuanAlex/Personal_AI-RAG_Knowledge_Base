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
        String tokens,                // jieba 分词结果（空格分隔），用于中文 BM25 全文检索

        // hierarchical provenance 字段（向后兼容：不存在的 store 填 null）
        String parentChunkId,
        String childrenChunkIds,      // JSON array string
        Integer chunkLevel,
        String headingPath,           // JSON array string
        Integer pageNo,
        String regionIds,             // JSON array string
        String bbox,                  // JSON array string
        String sourceSpans            // JSON string
) {

    /** 旧构造：不传 hierarchy 字段时使用（全填 null）。 */
    public VectorRecord(String id, String docId, String collection, String workspaceScope, int seq,
                        String content, String contextPrefix, float[] embedding, int tokenCount,
                        Map<String, String> metadata, String sourceUri, String contentHash,
                        String title, String tokens) {
        this(id, docId, collection, workspaceScope, seq, content, contextPrefix, embedding, tokenCount,
                metadata, sourceUri, contentHash, title, tokens,
                null, null, null, null, null, null, null, null);
    }
}
