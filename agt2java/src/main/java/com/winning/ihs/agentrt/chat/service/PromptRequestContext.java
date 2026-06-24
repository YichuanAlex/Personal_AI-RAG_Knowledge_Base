package com.winning.ihs.agentrt.chat.service;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.chat.group.GroupRouting;

import java.util.Map;

/**
 * 单次 {@link ChatService#prompt} / {@link ChatService#promptSyntheticUser} 调用的可变上下文。
 *
 * <p>在 {@link PromptInternalExecutor} 各阶段之间传递 session、agent、routing 等状态；
 * {@code effectiveAgent} / {@code resolvedAgent} 可能在群组 host 路由阶段被改写。
 */
final class PromptRequestContext {

    final String sessionId;
    final String userContent;
    final String extraSystemPrompt;
    final boolean syntheticUserText;
    final GroupRouting explicitRouting;
    final Map<String, Object> syntheticPartMetadata;

    String effectiveAgent;
    String effectiveModelId;
    AgentInfo resolvedAgent;

    PromptRequestContext(
            String sessionId,
            String userContent,
            String agentName,
            String modelId,
            String extraSystemPrompt,
            boolean syntheticUserText,
            GroupRouting groupRouting,
            Map<String, Object> syntheticPartMetadata) {
        this.sessionId = sessionId;
        this.userContent = userContent;
        this.extraSystemPrompt = extraSystemPrompt;
        this.syntheticUserText = syntheticUserText;
        this.explicitRouting = groupRouting != null ? groupRouting : GroupRouting.empty();
        this.syntheticPartMetadata = syntheticPartMetadata;
        this.effectiveAgent = agentName;
        this.effectiveModelId = modelId;
    }

    /** 非 synthetic 且用户正文非空 — 才走 NL 意图检测与群组用户路由。 */
    boolean hasVisibleUserText() {
        return !syntheticUserText && userContent != null && !userContent.isBlank();
    }
}
