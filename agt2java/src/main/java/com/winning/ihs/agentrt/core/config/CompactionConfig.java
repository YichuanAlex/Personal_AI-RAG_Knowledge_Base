package com.winning.ihs.agentrt.core.config;

/**
 * 上下文压缩配置 — 控制对话历史自动压缩与裁剪行为。
 * 镜像 TS ConfigInfoCompaction。
 */
public class CompactionConfig {
    private boolean auto = true; // 是否启用自动压缩
    private boolean prune = true; // 是否启用压缩后的裁剪（移除冗余内容）
    private MemoryFlushConfig memoryFlush = new MemoryFlushConfig(); // 内存刷盘配置

    public boolean isAuto() { return auto; }
    public void setAuto(boolean auto) { this.auto = auto; }
    public boolean isPrune() { return prune; }
    public void setPrune(boolean prune) { this.prune = prune; }
    public MemoryFlushConfig getMemoryFlush() { return memoryFlush; }

    /** 内存刷盘子配置 — 控制压缩时是否将内容刷入记忆存储 */
    public static class MemoryFlushConfig {
        private boolean enabled = false; // 是否启用内存刷盘

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
    }
}