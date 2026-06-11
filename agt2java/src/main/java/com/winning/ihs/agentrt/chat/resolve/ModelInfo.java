package com.winning.ihs.agentrt.chat.resolve;

/** 模型信息结果 — 对应 TS Provider.Model 类型 */
public class ModelInfo {
    private String providerID;
    private String modelID;

    public ModelInfo() { }

    public ModelInfo(String providerID, String modelID) {
        this.providerID = providerID;
        this.modelID = modelID;
    }

    public String getProviderID() { return this.providerID; }

    public void setProviderID(String providerID) { this.providerID = providerID; }

    public String getModelID() { return this.modelID; }

    public void setModelID(String modelID) { this.modelID = modelID; }

    public static ModelInfoBuilder builder() { return new ModelInfoBuilder(); }
}
