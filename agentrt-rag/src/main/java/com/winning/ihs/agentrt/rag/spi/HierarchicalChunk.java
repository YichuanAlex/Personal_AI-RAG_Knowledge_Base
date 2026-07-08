package com.winning.ihs.agentrt.rag.spi;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 层次结构块 —— 在 Chunk 基础上扩展 provenance 字段，不改 Chunk record。
 *
 * <p>每个 HierarchicalChunk 可以转回 Chunk (toChunk) 兼容现有 Contextualizer/Embedder/VectorStore 通道。
 */
public record HierarchicalChunk(
        int seq,
        String content,
        String contextPrefix,
        int tokenCount,
        Map<String, String> metadata,
        String parentChunkId,
        List<String> childrenChunkIds,
        int chunkLevel,
        List<String> headingPath,
        List<String> regionIds,
        double[] bbox,
        int pageNo,
        String sourceSpans
) {

    public HierarchicalChunk {
        if (metadata == null) metadata = Map.of();
        if (childrenChunkIds == null) childrenChunkIds = List.of();
        if (headingPath == null) headingPath = List.of();
        if (regionIds == null) regionIds = List.of();
    }

    /** 转回扁平 Chunk，供 embedder / vector store / contextualizer 等下游消费。 */
    public Chunk toChunk() {
        return new Chunk(seq, content, contextPrefix, tokenCount, metadata);
    }

    /** 从 flattend Chunk + hierarchical 字段构造。 */
    public static HierarchicalChunk fromChunk(Chunk chunk,
                                               String parentChunkId,
                                               List<String> childrenChunkIds,
                                               int chunkLevel,
                                               List<String> headingPath,
                                               List<String> regionIds,
                                               double[] bbox,
                                               int pageNo,
                                               String sourceSpans) {
        return new HierarchicalChunk(
                chunk.seq(), chunk.content(), chunk.contextPrefix(),
                chunk.tokenCount(), chunk.metadata(),
                parentChunkId, childrenChunkIds, chunkLevel,
                headingPath, regionIds, bbox, pageNo, sourceSpans
        );
    }
}