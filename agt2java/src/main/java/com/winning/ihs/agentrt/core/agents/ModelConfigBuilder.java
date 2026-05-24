package com.winning.ihs.agentrt.core.agents;

/** 智能体模型配置构建器，用于链式组装 ModelConfig 实例 */
public class ModelConfigBuilder {
    private String modelID; // 模型标识
    private String providerID; // 提供商标识

    public ModelConfigBuilder modelID(String modelID) { this.modelID = modelID; return this; }
    public ModelConfigBuilder providerID(String providerID) { this.providerID = providerID; return this; }
    public ModelConfig build() {
        ModelConfig mc = new ModelConfig();
        mc.setModelID(modelID); mc.setProviderID(providerID);
        return mc;
    }
}