package com.winning.ihs.agentrt.rag.spi;

/**
 * 切分选项。
 */
public record ChunkOptions(
        int sizeTokens,                 // 目标 token 数
        int overlapTokens,              // 重叠 token 数
        boolean contextualEnabled       // 是否生成上下文前缀
) {
    public static final ChunkOptions DEFAULT = new ChunkOptions(500, 80, true);
}
