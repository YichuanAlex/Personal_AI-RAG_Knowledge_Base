package com.winning.ihs.agentrt.rag.spi;

/**
 * 切分选项。
 */
public record ChunkOptions(
        int sizeTokens,                      // 目标 token 数
        int overlapTokens,                   // 重叠 token 数（仅超长原子文本 split 时生效）
        boolean contextualEnabled,           // 是否生成上下文前缀
        boolean hierarchicalEnabled,         // 是否启用层次结构分块
        int maxTokensHardLimit,              // 单块硬上限（0=同 sizeTokens）
        double forcedSplitOverlapRatio,      // 被迫 split 时的 overlap 比例（默认 0.12）
        boolean repeatTableHeader,           // split 后的 table 分段是否重复表头
        boolean keepHeaderFooterBlocks       // 是否保留 header/footer 为独立 chunk
) {
    public static final ChunkOptions DEFAULT = new ChunkOptions(500, 80, true, false, 0, 0.12, false, false);

    /** 推荐 hierarchical 默认值：heading/结构块零 overlap，仅超长文本 12% overlap。 */
    public static final ChunkOptions HIERARCHICAL = new ChunkOptions(500, 0, true, true, 800, 0.12, true, true);

    /** 兼容旧构造：3 参 → 8 参委托。 */
    public ChunkOptions(int sizeTokens, int overlapTokens, boolean contextualEnabled) {
        this(sizeTokens, overlapTokens, contextualEnabled, false, 0, 0.12, false, false);
    }

    public int effectiveMaxTokens() {
        return maxTokensHardLimit > 0 ? maxTokensHardLimit : sizeTokens;
    }
}
