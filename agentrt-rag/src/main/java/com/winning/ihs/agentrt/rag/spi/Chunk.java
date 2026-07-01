package com.winning.ihs.agentrt.rag.spi;

import java.util.Map;

/**
 * 文本块。
 */
public record Chunk(
        int seq,
        String content,
        String contextPrefix,           // contextual chunking 生成的上下文前缀（可空）
        int tokenCount,
        Map<String, String> metadata
) {}
