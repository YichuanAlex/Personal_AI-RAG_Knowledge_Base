package com.winning.ihs.agentrt.core.config;

/**
    * 主存储后端配置 — db（PostgreSQL）或 disk（JSON 文件）
    * 替代 deployment.mode 的 cluster/standalone 语义
 */
public class StoreConfig {

    public enum Mode { DB, DISK }

    private Mode mode = Mode.DB;

    public Mode getMode() { return mode; }

    public boolean isDb() { return mode == Mode.DB; }

    public boolean isDisk() { return mode == Mode.DISK; }

    /** 对外 API 使用的 store 名称：db | disk */
    public String getModeName() {
        return mode == Mode.DB ? "db" : "disk";
    }

    /** 兼容旧 deploymentMode API：cluster | standalone */
    public String legacyDeploymentMode() {
        return mode == Mode.DB ? "cluster" : "standalone";
    }

    /** 解析 store / deployment 别名 */
    public void setMode(String raw) {
        if (raw == null || raw.isBlank()) return;
        switch (raw.trim().toLowerCase()) {
            case "db", "cluster", "pg", "database" -> this.mode = Mode.DB;
            case "disk", "standalone", "file", "fs" -> this.mode = Mode.DISK;
            default -> { /* 未知值保留当前 mode */ }
        }
    }
}
