package com.winning.ihs.agentrt.core.config;

/**
 * RAG / Knowledge 模块配置项 —— 挂载在 AgentRTProp 下。
 * 最小化：仅包含 AgentRTProp 手动绑定需要的字段。
 * agentrt-rag 模块的完整 RagProperties 由 Spring Boot @ConfigurationProperties 独立管理。
 */
public class RagConfig {

    /** 总开关：agentrt.rag.enabled */
    private boolean enabled = true;

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
}
