package com.winning.ihs.agentrt.chat.loop;

import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.ProviderConfig;

import java.util.List;
import java.util.Map;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

/**
    * Agent 和 Provider 解析器 — 从会话消息中解析有效的 agent 名称
    * 并根据模型 ID 在配置中查找对应的 Provider ID
 */
public class AgentResolver {
    /** 从消息历史解析当前应使用的 agent（优先最近一条用户消息） */
    public static String effectiveAgent(String sessionId) {
        List<ChatMessage> msgs = MessageService.INSTANCE.getMessages(sessionId);
        for (int i = msgs.size() - 1; i >= 0; i--) {
            ChatMessage msg = msgs.get(i);
            if (msg == null || msg.getInfo() == null || msg.getInfo().getAgent() == null) {
                continue;
            }
            if (msg.getInfo().getMessageType() == ChatMsgType.USER) {
                return msg.getInfo().getAgent();
            }
            if (!hasToolPart(msg)) {
                return msg.getInfo().getAgent();
            }
        }
        return AgentRTProp.INSTANCE.getDefaultAgent();
    }

    private static boolean hasToolPart(ChatMessage msg) {
        if (msg.getParts() == null) {
            return false;
        }
        for (MessagePart part : msg.getParts()) {
            if (part != null && part.getType() == MsgPartType.TOOL) {
                return true;
            }
        }
        return false;
    }

    /** 根据模型 ID 解析 Provider ID — 在启用 Provider 配置中查找匹配的模型 */
    public static String resolveProviderId(String modelId) {
        Map<String, ProviderConfig> providers = AgentRTProp.INSTANCE.getProvider();
        List<String> enabled = AgentRTProp.INSTANCE.getEnabledProviders();
        if (providers == null || enabled == null) return "wxp-dashscope";
        for (String providerId : enabled) {
            ProviderConfig config = providers.get(providerId);
            if (config != null) {
                for (ProviderConfig.ModelConfig modelConfig : config.getModels().values()) {
                    if (modelConfig == null) {
                        continue;
                    }
                    String configModelId = modelConfig.getId();
                    if (configModelId == null || configModelId.isBlank()) {
                        continue;
                    }
                    if (configModelId.equals(modelId) || configModelId.contains(modelId)) {
                        return providerId;
                    }
                }
            }
        }
        return enabled.stream().findFirst().orElse("wxp-dashscope");
    }
}