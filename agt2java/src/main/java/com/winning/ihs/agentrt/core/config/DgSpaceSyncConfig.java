package com.winning.ihs.agentrt.core.config;

/**
 * 数字空间 Git 同步策略配置。
 */
public class DgSpaceSyncConfig {
    private int pullInterval = 300;
    private int cacheTtl = 3600;
    private int maxCachedUsers = 500;
    /** 是否从 Git 远程 clone/pull；false 时仅使用 {@code repo_root} 下已有本地目录 */
    private boolean gitEnabled = true;

    /**
     * 本地资产文件指纹定时扫描（dgspace watch）— 默认开启。
     *
     * 周期性 walk agents/doppel/groups 入口文件（agent.md / seat.yaml / group.yaml）
     * 比对 mtime+size 指纹，按最小范围 invalidate 缓存（用户/bundle 粒度），
     * 避免无变化时全量 reload 的开销。与 {@code gitEnabled} 互补：
     * Git 同步场景由 pull 触发 reload；本地编辑器直接改文件由本机制检测。
     */
    private boolean watchEnabled = true;
    /** watch 扫描周期（秒），最小 2s。 */
    private int watchIntervalSeconds = 5;

    public int getPullInterval() { return pullInterval; }
    public void setPullInterval(int pullInterval) { this.pullInterval = pullInterval; }
    public void setPull_interval(int pullInterval) { this.pullInterval = pullInterval; }
    public int getCacheTtl() { return cacheTtl; }
    public void setCacheTtl(int cacheTtl) { this.cacheTtl = cacheTtl; }
    public void setCache_ttl(int cacheTtl) { this.cacheTtl = cacheTtl; }
    public int getMaxCachedUsers() { return maxCachedUsers; }
    public void setMaxCachedUsers(int maxCachedUsers) { this.maxCachedUsers = maxCachedUsers; }
    public void setMax_cached_users(int maxCachedUsers) { this.maxCachedUsers = maxCachedUsers; }
    public boolean isGitEnabled() { return gitEnabled; }
    public void setGitEnabled(boolean gitEnabled) { this.gitEnabled = gitEnabled; }
    public void setGit_enabled(boolean gitEnabled) { this.gitEnabled = gitEnabled; }
    public boolean isWatchEnabled() { return watchEnabled; }
    public void setWatchEnabled(boolean watchEnabled) { this.watchEnabled = watchEnabled; }
    public void setWatch_enabled(boolean watchEnabled) { this.watchEnabled = watchEnabled; }
    public int getWatchIntervalSeconds() { return watchIntervalSeconds; }
    public void setWatchIntervalSeconds(int watchIntervalSeconds) { this.watchIntervalSeconds = watchIntervalSeconds; }
    public void setWatch_interval_seconds(int watchIntervalSeconds) { this.watchIntervalSeconds = watchIntervalSeconds; }
}
