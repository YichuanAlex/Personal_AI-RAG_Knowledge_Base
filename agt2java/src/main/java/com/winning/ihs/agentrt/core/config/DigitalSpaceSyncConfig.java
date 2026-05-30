package com.winning.ihs.agentrt.core.config;

/**
 * 数字空间 Git 同步策略配置。
 */
public class DigitalSpaceSyncConfig {
    private int pullInterval = 300;
    private int cacheTtl = 3600;
    private int maxCachedUsers = 500;
    /** 是否从 Git 远程 clone/pull；false 时仅使用 {@code repo_root} 下已有本地目录 */
    private boolean gitEnabled = true;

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
}
