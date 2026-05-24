package com.winning.ihs.agentrt.chat.resolve;

public class ModelInfoBuilder {
    private String providerID;
    private String modelID;

    public ModelInfoBuilder providerID(String providerID) { this.providerID = providerID; return this; }

    public ModelInfoBuilder modelID(String modelID) { this.modelID = modelID; return this; }

    public ModelInfo build() { return new ModelInfo(providerID, modelID); }
}
