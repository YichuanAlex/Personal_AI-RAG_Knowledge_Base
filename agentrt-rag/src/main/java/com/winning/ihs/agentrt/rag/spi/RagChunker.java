package com.winning.ihs.agentrt.rag.spi;

import java.util.ArrayList;
import java.util.List;

/**
 * 文档切分 Provider —— 默认固定大小+overlap。
 */
public interface RagChunker {

    /** 将解析后文档切为 Chunk 列表（拍平文本路径）。 */
    List<Chunk> chunk(ParsedDocument doc, ChunkOptions options);

    /**
     * 将结构化解构产物切为层次块列表。
     * <p>默认实现：拍平到纯文本后委托 chunk(ParsedDocument, ChunkOptions)，返回单层级 HierarchicalChunk。
     * 实现类可覆盖此方法以利用 blocks 结构做层次切分。</p>
     */
    default List<HierarchicalChunk> chunk(ParsedArtifact artifact, ChunkOptions options) {
        ParsedDocument flat = artifact.toLegacyDocument();
        List<Chunk> flatChunks = chunk(flat, options);
        List<HierarchicalChunk> result = new ArrayList<>(flatChunks.size());
        for (Chunk c : flatChunks) {
            result.add(HierarchicalChunk.fromChunk(c, null, List.of(), 0, List.of(), List.of(), null, 0, null));
        }
        return result;
    }
}
