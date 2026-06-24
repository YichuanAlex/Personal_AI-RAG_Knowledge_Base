package com.winning.ihs.agentrt.asset.bundle;

/**
 * 数字空间可扫描的资源类型 — 对应 PRD system/users 仓库内资源目录。
 */
public enum BundleAssetType {
    SKILL("skills"),
    MCP("mcp"),
    A2UI("a2ui"),
    TOOLS("tools"),
    KNOWLEDGE("knowledge"),
    REST("rest"),
    DBS("dbs"),
    JOB("jobs");

    private final String dirName;

    BundleAssetType(String dirName) {
        this.dirName = dirName;
    }

    public String dirName() {
        return dirName;
    }
}
