package com.winning.ihs.agentrt.core.config;

/**
 * 平台单仓 Git 配置 — {@code repo_root} 一次 clone/pull，内含 system/agents/groups。
 */
public class PlatformRepoConfig {
    private boolean enabled = true;
    private String url;
    private String branch = "main";

    public boolean isConfigured() {
        if (!enabled) {
            return false;
        }
        return url != null && !url.isBlank();
    }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }
    public String getBranch() { return branch; }
    public void setBranch(String branch) { this.branch = branch; }
}
