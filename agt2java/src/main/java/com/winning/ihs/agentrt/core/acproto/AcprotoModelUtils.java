package com.winning.ihs.agentrt.core.acproto;

import java.util.List;

/**
 * Model utility methods for ACP — mirrors TS agent/acproto/AcprotoModelUtils.ts.
 * Provides helpers for determining provider, availability, and default model.
 */
public class AcprotoModelUtils {

    private static final String DEFAULT_MODEL = "claude-sonnet-4-20250514"; // 默认模型标识

    /** 根据模型ID判断提供商名称
     * 模型ID通常遵循 "provider/model-name" 格式或包含提供商特定前缀
     * @param modelId 模型标识
     * @return 提供商名称（如 "anthropic"、"openai"、"google"） */
    public static String getProviderForModel(String modelId) {
        if (modelId == null || modelId.isEmpty()) { // 空模型ID返回 unknown
            return "unknown";
        }
        if (modelId.startsWith("claude") || modelId.contains("anthropic")) { // Claude/Anthropic 系列
            return "anthropic";
        }
        if (modelId.startsWith("gpt") || modelId.startsWith("o1") || modelId.startsWith("o3") || modelId.contains("openai")) { // GPT/OpenAI 系列
            return "openai";
        }
        if (modelId.startsWith("gemini") || modelId.contains("google")) { // Gemini/Google 系列
            return "google";
        }
        if (modelId.startsWith("deepseek")) { // DeepSeek 系列
            return "deepseek";
        }
        if (modelId.startsWith("qwen") || modelId.contains("dashscope")) { // 通义千问/DashScope 系列
            return "dashscope";
        }
        if (modelId.contains("/")) { // 包含 "/" 时提取前缀作为提供商
            return modelId.substring(0, modelId.indexOf('/'));
        }
        return "unknown";
    }

    /** 检查模型是否在可用模型列表中
     * @param modelId 要检查的模型标识
     * @param availableModels 可用模型标识列表
     * @return 模型可用时返回 true */
    public static boolean isModelAvailable(String modelId, List<String> availableModels) {
        if (modelId == null || availableModels == null) {
            return false;
        }
        return availableModels.contains(modelId);
    }

    /** 获取默认模型标识
     * @return 默认模型ID */
    public static String getDefaultModel() {
        return DEFAULT_MODEL;
    }
}