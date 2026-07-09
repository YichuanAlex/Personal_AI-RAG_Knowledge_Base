package com.winning.ihs.agentrt.rag.api;

import java.util.Map;

public record ChunkTreeNode(
        String id,
        int seq,
        Integer chunkLevel,
        String content,
        int tokenCount,
        String blockRole,
        String bbox,
        String headingPath,
        String parentChunkId,
        Integer pageNo,
        Map<String, String> metadata
) {}