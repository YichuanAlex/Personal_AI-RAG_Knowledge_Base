package com.winning.ihs.agentrt.core.format;


/**
 * 格式化器状态追踪 — 记录每个格式化器的使用情况和启用状态。
 */
public class FormaterState {
    private String language;          // 目标语言
    private String formatterId;       // 格式化器标识
    private long lastUsed;            // 上次使用时间戳
    private boolean enabled = true;   // 是否启用（默认 true）


    public FormaterState() { }


}