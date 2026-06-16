package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.chat.resolve.SystemPrompt;
import com.winning.ihs.agentrt.chat.service.ChatTemplate;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.avatar.AvatarHelper;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/** 系统提示 identity 段 — agent / avatar / provider 默认身份。 */
final class IdentityPromptBuilder {

    private static final Logger log = LoggerFactory.getLogger(IdentityPromptBuilder.class);

    private IdentityPromptBuilder() {
    }

    static String buildIdentitySegment(ChatTemplate template, String modelId, AgentInfo agent) {
        if (agent != null && agent.getPrompt() != null && !agent.getPrompt().isBlank()) {
            return agent.getPrompt();
        }
        if (AvatarHelper.isAvatar(agent)) {
            String avatarName = AvatarHelper.avatarDisplayName(agent);
            log.info("system-prompt-source avatar-fallback name={}", avatarName);
            if (AgentRTProp.INSTANCE.isZh()) {
                return "你是 " + avatarName + "，一名 AI 助手。请按照以下说明协助用户。";
            }
            return "You are " + avatarName + ", an AI assistant. Follow the instructions below to assist the user.";
        }
        if (template.getSystemPrompt() != null && !template.getSystemPrompt().isBlank()) {
            return template.getSystemPrompt();
        }
        List<String> providerPrompt = SystemPrompt.provider(modelId);
        if (providerPrompt == null || providerPrompt.isEmpty()) {
            return null;
        }
        return String.join("\n\n", providerPrompt);
    }

    static String buildAgentIdentityGuard(String agentName) {
        String normalized = (agentName == null || agentName.isBlank()) ? "unknown" : agentName.trim();
        if (AgentRTProp.INSTANCE.isZh()) {
            return String.join("\n",
                    "<agent-identity>",
                    "当前回合必须以智能体 '" + normalized + "' 的身份执行与回答。",
                    "若用户询问“你是哪个智能体/当前是谁在处理”，必须明确回答 '" + normalized + "'。",
                    "除非当前智能体就是 coordinator，否则不要自称 coordinator。",
                    "</agent-identity>"
            );
        }
        return String.join("\n",
                "<agent-identity>",
                "This turn must execute and answer as agent '" + normalized + "'.",
                "If asked which agent is handling the request, explicitly answer '" + normalized + "'.",
                "Do not claim to be coordinator unless the current agent is coordinator.",
                "</agent-identity>"
        );
    }
}
