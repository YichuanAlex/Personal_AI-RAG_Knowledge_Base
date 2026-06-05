package com.winning.ihs.agentrt.core.resource;

/**
 * 数字空间可扫描的资源类型 — 对应 PRD system/users 仓库内资源目录。
 */
public enum ResourceType {
    SKILL("skills"),
    MCP("mcp"),
    A2UI("a2ui"),
    TOOLS("tools"),
    KNOWLEDGE("knowledge"),
    JOB("jobs");

    private final String dirName;

    ResourceType(String dirName) {
        this.dirName = dirName;
    }

    public String dirName() {
        return dirName;
    }
}
