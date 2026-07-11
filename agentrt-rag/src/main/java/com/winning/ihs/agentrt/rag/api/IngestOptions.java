package com.winning.ihs.agentrt.rag.api;

/**
 * 摄入选项。
 */
public record IngestOptions(
        boolean contextualEnabled,      // 是否启用 contextual chunking
        boolean allowOverwrite,         // 是否覆盖已存在的同 docId 文档
        boolean forceReingest           // 同 KB 内容重复时: false=SKIP, true=REPLACE(删旧重灌, 供 parser/chunker 修复后重处理)
) {
    /** 兼容旧的 2 参构造(forceReingest 默认 false)。 */
    public IngestOptions(boolean contextualEnabled, boolean allowOverwrite) {
        this(contextualEnabled, allowOverwrite, false);
    }

    public static final IngestOptions DEFAULT = new IngestOptions(true, true, false);
}
