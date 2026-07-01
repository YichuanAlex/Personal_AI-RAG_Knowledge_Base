package com.winning.ihs.agentrt.rag.api;

/**
 * 摄入选项。
 */
public record IngestOptions(
        boolean contextualEnabled,      // 是否启用 contextual chunking
        boolean allowOverwrite          // 是否覆盖已存在的同 docId 文档
) {
    public static final IngestOptions DEFAULT = new IngestOptions(true, true);
}
