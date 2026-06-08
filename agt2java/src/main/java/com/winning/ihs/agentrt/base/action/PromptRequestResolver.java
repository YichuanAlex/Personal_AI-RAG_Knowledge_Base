package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.base.agtdto.PromptRequest;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.ProviderConfig;

/**
    * Prompt 请求解析工具类 — 从 PromptController 拆分
    * 负责从前端发送的 PromptRequest 中解析实际的模型 ID
    * 前端发送的 model 是 {providerID: "wxp-dashscope", modelID: "glm-5"}（配置 key）
    * 需要查找 provider 配置中 models.<key>.id 得到实际模型名（如 "glm-5.1"）
 */
public final class PromptRequestResolver {

    private PromptRequestResolver() {
        // 工具类，禁止实例化
    }

    /**
        * 从 PromptRequest 中解析实际的模型 ID
        * @param request 前端提交的 PromptRequest，其 model 字段为 "providerId/modelKey" 格式
        * @return 解析后的实际模型 ID，若无法解析则返回 modelKey 部分或原始值
     */
    public static String resolveModelId(PromptRequest request) {
        // 获取前端发送的模型标识字符串
        String modelStr = request.getModel();
        if (modelStr == null) return null;

        // 查找 provider/modelKey 分隔符
        int slashIndex = modelStr.indexOf('/');
        if (slashIndex > 0) {
            // 按 "/" 分割为 providerId 和 modelKey
            String providerId = modelStr.substring(0, slashIndex);
            String modelKey = modelStr.substring(slashIndex + 1);
            // 查找对应 provider 的模型配置
            ProviderConfig config = AgentRTProp.INSTANCE.getProvider().get(providerId);
            if (config != null && config.getModels() != null) {
                // 查找对应模型 key 的实际模型 ID
                ProviderConfig.ModelConfig modelConfig = config.getModels().get(modelKey);
                if (modelConfig != null && modelConfig.getId() != null) {
                    // 返回配置中的实际模型 ID（如 "glm-5.1"）
                    return modelConfig.getId();
                }
            }
            // 无法找到配置时返回 modelKey 作为默认值
            return modelKey;
        }
        // 无 "/" 分隔符时返回原始值
        return modelStr;
    }
}