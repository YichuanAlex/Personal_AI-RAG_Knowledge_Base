package com.winning.ihs.agentrt.core.provider;

/** Model 限制信息 — 对应 TS 端 ProviderModel.limit { context, input, output } */
public class ProviderLimit {
    private int context = 0;   // 上下文窗口大小限制
    private int input = 0;    // 输入 token 限制
    private int output = 0;   // 输出 token 限制

    public ProviderLimit() {}

    public ProviderLimit(int context, int input, int output) {
        this.context = context;
        this.input = input;
        this.output = output;
    }

    public int getContext() { return context; }
    public void setContext(int context) { this.context = context; }
    public int getInput() { return input; }
    public void setInput(int input) { this.input = input; }
    public int getOutput() { return output; }
    public void setOutput(int output) { this.output = output; }
}