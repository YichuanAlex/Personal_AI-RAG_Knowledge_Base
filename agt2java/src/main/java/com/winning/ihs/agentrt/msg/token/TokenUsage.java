package com.winning.ihs.agentrt.msg.token;

import com.winning.ihs.agentrt.msg.token.CacheTokens;

/**
 * Token usage statistics — mirrors TS tokens object.
 * Canonical definition merged from MessageV2 and MessagePart.
 */
// 令牌使用统计，对应 TS 侧的 tokens 对象，合并了 MessageV2 和 MessagePart 的定义
public class TokenUsage {
    private int input; // 输入令牌数
    private int output; // 输出令牌数
    private int reasoning; // 推理令牌数
    private CacheTokens cache; // 缓存令牌统计

    public TokenUsage() { }

    public TokenUsage(int input, int output, int reasoning, CacheTokens cache) {
        this.input = input;
        this.output = output;
        this.reasoning = reasoning;
        this.cache = cache;
    }

    public int getInput() { return input; }
    public void setInput(int input) { this.input = input; }
    public int getOutput() { return output; }
    public void setOutput(int output) { this.output = output; }
    public int getReasoning() { return reasoning; }
    public void setReasoning(int reasoning) { this.reasoning = reasoning; }
    public CacheTokens getCache() { return cache; }
    public void setCache(CacheTokens cache) { this.cache = cache; }

    // 构建器模式入口
    public static TokenUsageBuilder builder() { return new TokenUsageBuilder(); }

    // 令牌使用统计的构建器类
    public static class TokenUsageBuilder {
        private int input; // 待构建的输入令牌数
        private int output; // 待构建的输出令牌数
        private int reasoning; // 待构建的推理令牌数
        private CacheTokens cache; // 待构建的缓存令牌统计

        public TokenUsageBuilder input(int input) { this.input = input; return this; }
        public TokenUsageBuilder output(int output) { this.output = output; return this; }
        public TokenUsageBuilder reasoning(int reasoning) { this.reasoning = reasoning; return this; }
        public TokenUsageBuilder cache(CacheTokens cache) { this.cache = cache; return this; }
        public TokenUsage build() { return new TokenUsage(input, output, reasoning, cache); }
    }
}