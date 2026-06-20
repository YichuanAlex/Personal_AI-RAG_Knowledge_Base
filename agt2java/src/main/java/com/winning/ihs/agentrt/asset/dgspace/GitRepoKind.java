package com.winning.ihs.agentrt.asset.dgspace;

/**
 * Git 同步边界 — 平台单仓 vs 每用户 doppel 仓。
 */
public enum GitRepoKind {
    /** {@code repo_root}/ — 含 system、agents、groups */
    PLATFORM,
    /** {@code doppel/{userCode}/} */
    DOPPEL_USER
}
