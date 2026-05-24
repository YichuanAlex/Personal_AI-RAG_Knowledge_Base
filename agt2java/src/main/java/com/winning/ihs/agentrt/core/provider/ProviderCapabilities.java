package com.winning.ihs.agentrt.core.provider;

/** Model 能力信息 — 对应 TS 端 ProviderModel.capabilities { reasoning, ... } */
public class ProviderCapabilities {
    private boolean reasoning = false;    // 是否支持推理模式
    private boolean temperature = true;   // 是否支持温度参数
    private boolean attachment = false;   // 是否支持附件上传
    private boolean toolcall = true;      // 是否支持工具调用

    public ProviderCapabilities() {}

    public ProviderCapabilities(boolean reasoning, boolean temperature, boolean attachment, boolean toolcall) {
        this.reasoning = reasoning;
        this.temperature = temperature;
        this.attachment = attachment;
        this.toolcall = toolcall;
    }

    public boolean isReasoning() { return reasoning; }
    public void setReasoning(boolean reasoning) { this.reasoning = reasoning; }
    public boolean isTemperature() { return temperature; }
    public void setTemperature(boolean temperature) { this.temperature = temperature; }
    public boolean isAttachment() { return attachment; }
    public void setAttachment(boolean attachment) { this.attachment = attachment; }
    public boolean isToolcall() { return toolcall; }
    public void setToolcall(boolean toolcall) { this.toolcall = toolcall; }
}