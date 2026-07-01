package com.winning.ihs.agentrt.rag.spi;

import java.util.List;

/**
 * 文档切分 Provider —— 默认固定大小+overlap。
 */
public interface RagChunker {

    /** 将解析后文档切为 Chunk 列表。 */
    List<Chunk> chunk(ParsedDocument doc, ChunkOptions options);
}
