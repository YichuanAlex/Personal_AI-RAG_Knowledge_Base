package com.winning.ihs.agentrt.core.config;

/** 定时任务开关 — 镜像 TS ConfigInfoJob */
public class JobEnabledConfig {
    private boolean enabled = true; // 是否启用定时任务

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
}