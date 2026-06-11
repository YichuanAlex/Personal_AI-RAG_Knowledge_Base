package com.winning.ihs.agentrt.core.config;

/**
 * 数字分身全局配置 — 对应 TS ConfigAvatar。
 */
public class AvatarConfig {
    private String repoBaseUrl;
    private String cacheDir = ".run/avatar-bundles";
    private int cacheTtl = 3600;
    private int maxCachedUsers = 500;
    private int pullInterval = 300;
    private AvatarAuthConfig auth;

    public boolean isConfigured() {
        return repoBaseUrl != null && !repoBaseUrl.isBlank();
    }

    public String getRepoBaseUrl() { return repoBaseUrl; }
    public void setRepoBaseUrl(String repoBaseUrl) { this.repoBaseUrl = repoBaseUrl; }
    public String getCacheDir() { return cacheDir; }
    public void setCacheDir(String cacheDir) { this.cacheDir = cacheDir; }
    public int getCacheTtl() { return cacheTtl; }
    public void setCacheTtl(int cacheTtl) { this.cacheTtl = cacheTtl; }
    public int getMaxCachedUsers() { return maxCachedUsers; }
    public void setMaxCachedUsers(int maxCachedUsers) { this.maxCachedUsers = maxCachedUsers; }
    public int getPullInterval() { return pullInterval; }
    public void setPullInterval(int pullInterval) { this.pullInterval = pullInterval; }
    public AvatarAuthConfig getAuth() { return auth; }
    public void setAuth(AvatarAuthConfig auth) { this.auth = auth; }
}