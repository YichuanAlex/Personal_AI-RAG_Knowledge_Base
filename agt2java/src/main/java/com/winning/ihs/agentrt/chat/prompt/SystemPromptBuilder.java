package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.base.service.AgentService;
import com.winning.ihs.agentrt.chat.resolve.A2uiPrompt;
import com.winning.ihs.agentrt.chat.service.ChatTemplate;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * 系统提示编排入口 — 组装 LLM system prompt 各 segment。
 *
 * 具体片段由同包下的 *PromptBuilder 负责；本类只做顺序编排与对外 API。
 */
public final class SystemPromptBuilder {

    private static final Logger log = LoggerFactory.getLogger(SystemPromptBuilder.class);

    private SystemPromptBuilder() {
    }

    public static String buildSystemPrompt(ChatTemplate template, String modelId, String extraSystemPrompt) {
        return String.join("\n\n", buildSystemPromptSegments(template, modelId, extraSystemPrompt));
    }

    public static List<String> buildSystemPromptSegments(ChatTemplate template, String modelId, String extraSystemPrompt) {
        List<String> segments = new ArrayList<>();
        AgentInfo agent = AgentService.INSTANCE.getAgent(template.getAgentName());

        String identity = IdentityPromptBuilder.buildIdentitySegment(template, modelId, agent);
        if (identity != null && !identity.isBlank()) {
            log.info("system-prompt-source agent={} length={}", template.getAgentName(), identity.length());
            segments.add(identity);
        }

        String instructions = InstructionsLoader.buildInstructionsSegment();
        if (instructions != null && !instructions.isBlank()) {
            segments.add(instructions);
        }

        String context = ContextPromptBuilder.buildContextSegment(template, modelId, extraSystemPrompt, agent);
        if (context != null && !context.isBlank()) {
            segments.add(context);
        }

        for (String a2uiSegment : A2uiPrompt.instructions(agent)) {
            if (a2uiSegment != null && !a2uiSegment.isBlank()) {
                segments.add(a2uiSegment);
            }
        }
        return segments;
    }

    public static String buildReminder(String modelId, AgentInfo agent) {
        return ReminderBuilder.buildReminder(modelId, agent);
    }

    public static String buildReminder(String modelId) {
        return buildReminder(modelId, null);
    }

    // --- 测试与兼容委托 ---

    static String buildInstructionsSegment() {
        return InstructionsLoader.buildInstructionsSegment();
    }

    static String buildDgSpaceBlock() {
        return DgSpacePromptBuilder.buildDgSpaceBlock();
    }

    static String buildAvatarConflictPolicyBlock(AgentInfo agent) {
        return AvatarPromptBuilder.buildAvatarConflictPolicyBlock(agent);
    }

    static String buildToolDiscoveryBlock(AgentInfo agent) {
        return ToolDiscoveryPromptBuilder.buildToolDiscoveryBlock(agent);
    }

    static String buildDeferredCatalogSummaries(AgentInfo agent) {
        return ToolDiscoveryPromptBuilder.buildDeferredCatalogSummaries(agent);
    }

    static String buildMcpUsageBlock(AgentInfo agent) {
        return McpPromptBuilder.buildMcpUsageBlock(agent);
    }

    static String buildRestUsageBlock() {
        return RestPromptBuilder.buildRestUsageBlock();
    }

    static String buildDbToolsBlock() {
        return DbPromptBuilder.buildDbToolsBlock();
    }

    static String buildCapabilityRoutingBlock(AgentInfo agent) {
        return CapabilityRoutingPromptBuilder.buildCapabilityRoutingBlock(agent);
    }

    static String buildRestContextBlock() {
        return RestPromptBuilder.buildRestContextBlock();
    }

    public static String loadInstructionPrompt() {
        return InstructionsLoader.loadInstructionPrompt();
    }
}
