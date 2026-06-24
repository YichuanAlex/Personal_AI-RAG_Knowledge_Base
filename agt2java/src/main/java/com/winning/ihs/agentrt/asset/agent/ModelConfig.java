package com.winning.ihs.agentrt.asset.agent;

/**
 * 智能体模型配置 — mirrors TS AgentInfo.model 1:1。
 *
 * 指定智能体使用的模型和提供商。
 * 格式: providerID/modelID（如 "wxp-dashscope/glm-5"）。
 */
public class ModelConfig {

    private String modelID; // 模型标识（如 "glm-5"）
    private String providerID; // 提供商标识（如 "wxp-dashscope"）

    public ModelConfig() { }

    public String getModelID() { return this.modelID; }
    public void setModelID(String modelID) { this.modelID = modelID; }
    public String getProviderID() { return this.providerID; }
    public void setProviderID(String providerID) { this.providerID = providerID; }

    public static ModelConfigBuilder builder() { return new ModelConfigBuilder(); }
}