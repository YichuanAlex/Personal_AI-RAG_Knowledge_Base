package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.chat.service.ChatTemplate;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.avatar.AvatarInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/** 系统提示 identity 段 — agent / avatar / provider 默认身份。 */
final class IdentityPromptBuilder {

    private static final Logger log = LoggerFactory.getLogger(IdentityPromptBuilder.class);

    static final IdentitySegmentBuilder IDENTITY = new IdentitySegmentBuilder();
    static final AgentIdentityGuardBuilder AGENT_GUARD = new AgentIdentityGuardBuilder();

    private IdentityPromptBuilder() {
    }

    static String buildIdentitySegment(ChatTemplate template, String modelId, AgentInfo agent) {
        return IDENTITY.buildOrEmpty(new SysPromptContext(template, modelId, null, agent));
    }

    static String buildAgentIdentityGuard(String agentName) {
        ChatTemplate template = new ChatTemplate();
        template.setAgentName(agentName);
        return AGENT_GUARD.buildOrEmpty(new SysPromptContext(template, null, null, null));
    }

    /** 顶层 identity 段。 */
    static final class IdentitySegmentBuilder extends AbsSysPromptBuilder {

        IdentitySegmentBuilder() {
            super("identity");
        }

        @Override
        public String build(SysPromptContext ctx) {
            ChatTemplate template = ctx.template();
            String modelId = ctx.modelId();
            AgentInfo agent = ctx.agent();
            if (agent != null && agent.getPrompt() != null && !agent.getPrompt().isBlank()) {
                return agent.getPrompt();
            }
            if (AvatarInfo.isAvatar(agent)) {
                String avatarName = AvatarInfo.displayName(agent);
                log.info("system-prompt-source avatar-fallback name={}", avatarName);
                if (zh()) {
                    return "你是 " + avatarName + "，一名 AI 助手。请按照以下说明协助用户。";
                }
                return "You are " + avatarName + ", an AI assistant. Follow the instructions below to assist the user.";
            }
            if (template != null && template.getSystemPrompt() != null && !template.getSystemPrompt().isBlank()) {
                return template.getSystemPrompt();
            }
            List<String> providerPrompt = ProviderPromptBuilder.provider(modelId);
            if (providerPrompt == null || providerPrompt.isEmpty()) {
                return null;
            }
            return String.join("\n\n", providerPrompt);
        }
    }

    /** context 内 agent 身份护栏。 */
    static final class AgentIdentityGuardBuilder extends AbsSysPromptBuilder {

        AgentIdentityGuardBuilder() {
            super("agent-identity");
        }

        @Override
        public String build(SysPromptContext ctx) {
            String agentName = ctx.template() != null ? ctx.template().getAgentName() : null;
            String normalized = (agentName == null || agentName.isBlank()) ? "unknown" : agentName.trim();
            if (zh()) {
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
}
