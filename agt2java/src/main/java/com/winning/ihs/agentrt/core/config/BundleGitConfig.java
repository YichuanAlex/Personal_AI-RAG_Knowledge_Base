package com.winning.ihs.agentrt.core.config;

/**
 * Bundle Git 分发配置 — 对应 TS ConfigBundle.Item.git。
 */
public class BundleGitConfig {
    private String url;
    private String branch = "main";
    private AvatarAuthConfig auth;

    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }
    public String getBranch() { return branch; }
    public void setBranch(String branch) { this.branch = branch; }
    public AvatarAuthConfig getAuth() { return auth; }
    public void setAuth(AvatarAuthConfig auth) { this.auth = auth; }
}