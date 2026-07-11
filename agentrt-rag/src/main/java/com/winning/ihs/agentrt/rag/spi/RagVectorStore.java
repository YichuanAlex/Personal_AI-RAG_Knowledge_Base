package com.winning.ihs.agentrt.rag.spi;

import java.util.List;
import java.util.Map;

/**
 * 向量存储 Provider —— 默认 pgvector，可换 Qdrant 等。
 */
public interface RagVectorStore {

    /** 批量写入/更新。 */
    void upsert(List<VectorRecord> records);

    /** 向量检索。 */
    List<ScoredRecord> search(float[] queryVector, int topK, Map<String, String> filters, String scope, String collection);

    /** 按 docId + scope 删除。 */
    int deleteByDoc(String docId, String scope, String collection);

    /** 建表 + HNSW 索引（幂等）。dimension 由 RagEmbedder 提供，换模型时自适应。 */
    void ensureSchema(int dimension);

    /** small-to-big: 获取指定 docId 下相邻 seq 的 chunk 内容。默认空（不支持）。 */
    default List<Chunk> getAdjacentChunks(String docId, int seq, int adjacentCount, String scope, String collection) {
        return List.of();
    }

    /** 按 parentChunkId 获取所有子 chunk。默认空（不支持）。 */
    default List<VectorRecord> getChildrenByParentId(String parentChunkId, String scope, String collection) {
        return List.of();
    }

    /** 按 chunk ID 获取单个记录。默认空（不支持）。 */
    default VectorRecord getChunkById(String chunkId, String scope, String collection) {
        return null;
    }

    /**
     * KB(collection+scope)范围内, 查找 normalized content hash 相同的其它文档 docId。
     * 用于幂等摄入去重(同一 PDF 重复上传得到不同 docId)。默认空(不支持去重)。
     */
    default List<String> findDocIdsByContentHash(String contentHash, String scope, String collection) {
        return List.of();
    }

    /** 记录/更新文档级 content hash(供后续去重比对)。默认 no-op。 */
    default void setDocContentHash(String docId, String contentHash) {
    }
}
