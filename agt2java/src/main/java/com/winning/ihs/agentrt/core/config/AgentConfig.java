package com.winning.ihs.agentrt.core.config;

/**
    * Agent 配置 — 控制单个 Agent 的启用/禁用状态
 */
public class AgentConfig {
    private boolean enable = true; // 是否启用该 Agent

    public boolean isEnable() { return enable; }
    public void setEnable(boolean enable) { this.enable = enable; }
}