package com.winning.ihs.agentrt.core.config;

/**
 * 主存储后端配置 — db（PostgreSQL）或 disk（JSON 文件）。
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

    public void setMode(String raw) {
        if (raw == null || raw.isBlank()) return;
        switch (raw.trim().toLowerCase()) {
            case "db", "pg", "database" -> this.mode = Mode.DB;
            case "disk", "file", "fs" -> this.mode = Mode.DISK;
            default -> { /* 未知值保留当前 mode */ }
        }
    }
}
