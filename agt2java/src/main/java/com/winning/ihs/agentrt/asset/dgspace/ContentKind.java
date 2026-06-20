package com.winning.ihs.agentrt.asset.dgspace;

/**
 * 数字空间逻辑分区 — 与 {@link DgSpacePaths} 目录对应，非 Git 边界。
 */
public enum ContentKind {
    SYSTEM,
    AGENTS,
    DOPPEL,
    GROUP;

    /** 是否需要 {@code userId} 才能定位本地路径（仅 doppel）。 */
    public boolean requiresUserId() {
        return this == DOPPEL;
    }
}
