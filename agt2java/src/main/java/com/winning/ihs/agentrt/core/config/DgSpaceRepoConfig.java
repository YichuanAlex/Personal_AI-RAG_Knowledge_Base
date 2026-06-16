package com.winning.ihs.agentrt.core.config;

/**
 * 数字空间单仓库配置 — system / agents 等固定 Git 仓。
 */
public class DgSpaceRepoConfig {
    private boolean enabled = true;
    private String url;
    private String branch = "main";
    private String local;

    /**
     * 仓库是否已配置 — Git 模式需 URL，disk/local-only 模式只需 local 子目录名。
     * <p>disk 模式下用户仅设 repo-root，不配 git URL，此时 enabled + local 非空即可视为 configured，
     * 否则 {@code scanDgSpaceAgents()} 会因 url==null 而整段跳过，导致本地目录下的 agent 无法加载。
     */
    public boolean isConfigured() {
        if (!enabled) return false;
        // Git 模式：URL 必须非空
        if (url != null && !url.isBlank()) return true;
        // Disk/local-only 模式：local 子目录名非空（如 "agents"/"system"）
        return local != null && !local.isBlank();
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
