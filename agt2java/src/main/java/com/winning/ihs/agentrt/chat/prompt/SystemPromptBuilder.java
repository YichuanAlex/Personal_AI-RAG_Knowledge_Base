package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.group.EffectiveAgentResolver;
import com.winning.ihs.agentrt.chat.service.ChatTemplate;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * 系统提示编排入口 — 组装 LLM system prompt 各 segment。
 *
 * <p>运行时由 {@link com.winning.ihs.agentrt.chat.loop.LLMLoopTurn} 调用
 * {@link #buildSystemPromptSegments}；各片段逻辑在同包 *PromptBuilder 中。
 */
public final class SystemPromptBuilder {

    private static final Logger log = LoggerFactory.getLogger(SystemPromptBuilder.class);

    private SystemPromptBuilder() {
    }

    /** 构建 system prompt 片段列表（每段对应一条 {@code SystemMessage}）。 */
    public static List<String> buildSystemPromptSegments(ChatTemplate template, String modelId,
                                                         String extraSystemPrompt, AgentInfo agent) {
        if (agent == null) {
            Agent runtime = EffectiveAgentResolver.resolveRuntime(template.getAgentName());
            agent = runtime != null ? runtime.info() : null;
        }
        SysPromptContext ctx = new SysPromptContext(template, modelId, extraSystemPrompt, agent);
        List<String> segments = new ArrayList<>();
        for (ItfSysPromptBuilder builder : SysPromptRegistry.TOP_LEVEL) {
            for (String segment : builder.buildSegments(ctx)) {
                if (segment.isBlank()) {
                    continue;
                }
                if ("identity".equals(builder.segmentName())) {
                    log.info("system-prompt-source agent={} length={}", template.getAgentName(), segment.length());
                }
                segments.add(segment);
            }
        }
        return segments;
    }

    /** 兼容旧调用；优先使用带 {@link AgentInfo} 的重载。 */
    public static List<String> buildSystemPromptSegments(ChatTemplate template, String modelId,
                                                         String extraSystemPrompt) {
        return buildSystemPromptSegments(template, modelId, extraSystemPrompt, null);
    }
}
