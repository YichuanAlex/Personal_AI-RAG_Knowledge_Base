package com.winning.ihs.agentrt.core.config;

import java.util.Map;

/**
 * LLM Provider 配置 — 描述一个 AI 模型提供商的连接信息和模型列表。
 * 镜像 TS ConfigInfoProvider。
 */
public class ProviderConfig {
    private String name; // Provider 显示名称
    private String npm; // Provider 对应的 npm 包名
    private Map<String, ModelConfig> models = Map.of(); // Provider 下的模型配置映射
    private Map<String, String> options = Map.of(); // Provider 连接选项（如 API Key 配置等）

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getNpm() { return npm; }
    public void setNpm(String npm) { this.npm = npm; }
    public Map<String, ModelConfig> getModels() { return models; }
    public void setModels(Map<String, ModelConfig> models) { this.models = models; }
    public Map<String, String> getOptions() { return options; }
    public void setOptions(Map<String, String> options) { this.options = options; }

    /** 解析 npm 包名：优先使用配置中的 npm 字段，否则根据 providerID 推断 */
    public String resolveNpm(String providerID) {
        if (npm != null && !npm.isEmpty()) return npm; // 配置中有显式 npm 包名则直接使用
        return inferNpm(providerID); // 否则根据 providerID 推断默认包名
    }

    /** 根据 provider ID 推断对应的 npm 包名，未知 ID 默认使用 openai-compatible */
    public static String inferNpm(String providerID) {
        if (providerID == null) return "@ai-sdk/openai-compatible"; // null 时使用通用兼容包
        switch (providerID) {
            case "openrouter": return "@openrouter/ai-sdk-provider";
            case "gateway": return "@ai-sdk/gateway";
            case "cerebras": return "@ai-sdk/cerebras";
            case "togetherai": return "@ai-sdk/togetherai";
            case "xai": return "@ai-sdk/xai";
            case "deepinfra": return "@ai-sdk/deepinfra";
            case "azure": return "@ai-sdk/azure";
            case "openai": return "@ai-sdk/openai";
            case "anthropic": return "@ai-sdk/anthropic";
            case "bedrock": return "@ai-sdk/amazon-bedrock";
            case "google-vertex": return "@ai-sdk/google-vertex";
            case "google": return "@ai-sdk/google";
            case "mistral": return "@ai-sdk/mistral";
            case "cohere": return "@ai-sdk/cohere";
            case "perplexity": return "@ai-sdk/perplexity";
            case "groq": return "@ai-sdk/groq";
            case "sap": return "@mymediset/sap-ai-provider";
            default: return "@ai-sdk/openai-compatible";
        }
    }

    /** 模型配置 — 描述单个 AI 模型的参数和能力 */
    public static class ModelConfig {
        private String id; // 模型唯一标识
        private String name; // 模型显示名称
        private String apiId; // 模型在 API 中的实际调用 ID
        private int maxOutputTokens = 0; // 最大输出 token 数（0 表示不限）
        private int contextWindow = 0; // 上下文窗口大小（0 表示不限）
        private boolean reasoning = false; // 是否支持推理模式
        private boolean thinking = false; // 是否支持思考模式（extended thinking）
        private String releaseDate = ""; // 模型发布日期
        private Map<String, Object> capabilities = Map.of(); // 模型额外能力描述

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getApiId() { return apiId; }
        public void setApiId(String apiId) { this.apiId = apiId; }
        public int getMaxOutputTokens() { return maxOutputTokens; }
        public void setMaxOutputTokens(int maxOutputTokens) { this.maxOutputTokens = maxOutputTokens; }
        public int getContextWindow() { return contextWindow; }
        public void setContextWindow(int contextWindow) { this.contextWindow = contextWindow; }
        public boolean isReasoning() { return reasoning; }
        public void setReasoning(boolean reasoning) { this.reasoning = reasoning; }
        public boolean isThinking() { return thinking; }
        public void setThinking(boolean thinking) { this.thinking = thinking; }
        public String getReleaseDate() { return releaseDate; }
        public void setReleaseDate(String releaseDate) { this.releaseDate = releaseDate; }
        public Map<String, Object> getCapabilities() { return capabilities; }
        public void setCapabilities(Map<String, Object> capabilities) { this.capabilities = capabilities; }
    }
}