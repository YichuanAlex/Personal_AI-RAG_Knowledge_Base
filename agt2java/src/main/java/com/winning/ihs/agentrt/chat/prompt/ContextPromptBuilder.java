package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.chat.service.ChatTemplate;
import com.winning.ihs.agentrt.core.agents.AgentInfo;

/** 运行时 context 段 — 环境、工具、skills、patient-context 等。 */
final class ContextPromptBuilder {

    private ContextPromptBuilder() {
    }

    static String buildContextSegment(ChatTemplate template, String modelId, String extraSystemPrompt, AgentInfo agent) {
        StringBuilder sb = new StringBuilder();
        sb.append(IdentityPromptBuilder.buildAgentIdentityGuard(template.getAgentName()));
        sb.append(OutputLanguagePromptBuilder.buildOutputLanguageBlock());
        sb.append(EnvPromptBuilder.buildEnvBlock(modelId));
        sb.append(DgSpacePromptBuilder.buildDgSpaceBlock());
        sb.append(AvatarPromptBuilder.buildAvatarConflictPolicyBlock(agent));
        sb.append(buildToolBlocks(agent));
        sb.append(ToolSearchRouteBuilder.buildCapabilityRoutingBlock(agent));
        sb.append(RestPromptBuilder.buildRestContextBlock());
        sb.append(DbPromptBuilder.buildDbToolsBlock());

        if (extraSystemPrompt != null && !extraSystemPrompt.isBlank()) {
            sb.append("\n\n<patient-context>\n").append(extraSystemPrompt).append("\n</patient-context>");
        }
        sb.append(SkillsPromptBuilder.buildAvailableSkillsBlock(agent));
        return sb.toString();
    }

    private static String buildToolBlocks(AgentInfo agent) {
        if (ToolSearchPromptSupport.isFederatedDiscoveryActive(agent)) {
            StringBuilder sb = new StringBuilder();
            sb.append(ToolSearchPromptBuilder.buildToolDiscoveryBlock(agent));
            sb.append(ToolSearchPromptBuilder.buildDeferredCatalogSummaries(agent));
            return sb.toString();
        }
        StringBuilder sb = new StringBuilder();
        sb.append(McpPromptBuilder.buildMcpUsageBlock(agent));
        sb.append(RestPromptBuilder.buildRestUsageBlock());
        return sb.toString();
    }
}
