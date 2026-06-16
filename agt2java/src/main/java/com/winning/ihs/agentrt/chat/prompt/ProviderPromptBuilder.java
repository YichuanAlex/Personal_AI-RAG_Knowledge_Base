package com.winning.ihs.agentrt.chat.prompt;

import java.util.List;

/** 按模型选择 provider 兜底身份 prompt — 无 agent/avatar 配置时的最后 fallback。 */
public final class ProviderPromptBuilder {

    private ProviderPromptBuilder() {
    }

    /** 按 modelId 选择模型族默认身份文案（含图表规则）。 */
    public static List<String> provider(String modelId) {
        if (modelId == null || modelId.isBlank()) {
            return List.of(ProviderPromptTexts.defaultPrompt());
        }
        if (modelId.contains("claude")) {
            return List.of(ProviderPromptTexts.anthropicPrompt());
        }
        if (modelId.contains("gpt-5")) {
            return List.of(ProviderPromptTexts.codexPrompt());
        }
        if (modelId.contains("gpt-") || modelId.contains("o1") || modelId.contains("o3")) {
            return List.of(ProviderPromptTexts.beastPrompt());
        }
        if (modelId.contains("gemini-")) {
            return List.of(ProviderPromptTexts.geminiPrompt());
        }
        return List.of(ProviderPromptTexts.defaultPrompt());
    }
}
