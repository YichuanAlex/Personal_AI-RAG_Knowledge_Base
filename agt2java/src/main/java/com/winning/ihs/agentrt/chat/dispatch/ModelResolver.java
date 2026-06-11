package com.winning.ihs.agentrt.chat.dispatch;

import com.winning.ihs.agentrt.chat.resolve.LastModel;
import com.winning.ihs.agentrt.chat.resolve.ModelInfo;

/**
 * 模型解析器 — 将 "provider/model" 格式的字符串解析为 ModelInfo。
 *
 * 从 PromptCommand.java 提取：parseModel()。
 */
public class ModelResolver {

    /**
     * 将模型字符串 "provider/model" 解析为 ModelInfo — 对应 TS Provider.parseModel。
     *
     * @param modelStr 模型字符串（如 "openai/gpt-4", "anthropic/claude-3"）
     * @return ModelInfo，含 providerID 和 modelID
     */
    static ModelInfo parseModel(String modelStr) {
        if (modelStr == null || modelStr.isEmpty()) {
            return LastModel.lastModel(null);
        }
        int slashIndex = modelStr.indexOf('/');
        if (slashIndex > 0) {
            return new ModelInfo(
                    modelStr.substring(0, slashIndex),
                    modelStr.substring(slashIndex + 1));
        }
        // 无斜杠 — 整串视为 modelID，使用默认 provider
        return new ModelInfo("openai", modelStr);
    }
}