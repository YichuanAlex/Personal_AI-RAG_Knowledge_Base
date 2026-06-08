package com.winning.ihs.agentrt.core.config;

/**
    * Bundle 配置 — 描述一个技能包（bundle）的加载信息
    * 包括 ID、路径、启用状态、优先级和 UI 协议
 */
public class BundleConfig {
    private String id; // Bundle 标识
    private String path; // Bundle 文件路径
    private boolean enabled = true; // 是否启用该 Bundle
    private int priority = 100; // Bundle 加载优先级（数值越大优先级越高）
    private String uiProtocol; // Bundle 使用的 UI 协议
    private BundleGitConfig git; // Bundle Git 分发配置

    public boolean hasGit() { return git != null && git.getUrl() != null && !git.getUrl().isBlank(); }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getPath() { return path; }
    public void setPath(String path) { this.path = path; }
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public int getPriority() { return priority; }
    public void setPriority(int priority) { this.priority = priority; }
    public String getUiProtocol() { return uiProtocol; }
    public void setUiProtocol(String uiProtocol) { this.uiProtocol = uiProtocol; }
    public BundleGitConfig getGit() { return git; }
    public void setGit(BundleGitConfig git) { this.git = git; }
}