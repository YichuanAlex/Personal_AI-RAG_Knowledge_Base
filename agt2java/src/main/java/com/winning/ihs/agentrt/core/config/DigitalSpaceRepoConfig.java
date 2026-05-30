package com.winning.ihs.agentrt.core.config;

/**
 * 数字空间单仓库配置 — system / agents 等固定 Git 仓。
 */
public class DigitalSpaceRepoConfig {
    private boolean enabled = true;
    private String url;
    private String branch = "main";
    private String local;

    public boolean isConfigured() {
        return enabled && url != null && !url.isBlank();
    }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }
    public String getBranch() { return branch; }
    public void setBranch(String branch) { this.branch = branch; }
    public String getLocal() { return local; }
    public void setLocal(String local) { this.local = local; }
}
