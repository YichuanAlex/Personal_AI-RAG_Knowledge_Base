package com.winning.ihs.agentrt.asset.builtin;

import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.policy.A2uiPolicy;
import com.winning.ihs.agentrt.asset.policy.McpPolicy;
import com.winning.ihs.agentrt.asset.policy.SkillsPolicy;
import com.winning.ihs.agentrt.asset.policy.ToolsPolicy;

import com.winning.ihs.agentrt.core.config.AgentRTProp;

import java.util.List;
import java.util.Map;

/**
 * summary 智能体定义 — mirrors TS AgentDefaults.buildSummary() 1:1。
 *
 * 内部隐藏智能体，拒绝所有工具/技能/A2UI/MCP。
 */
public class SummaryAgent {

    private static final String PROMPT_EN = // 英文提示词：对话摘要生成规则
            "You are a helpful AI assistant tasked with summarizing conversations.\n\n" +
            "When asked to summarize, provide a detailed but concise summary of the conversation.\n" +
            "Focus on information that would be helpful for continuing the conversation, including:\n" +
            "- What was done\n" +
            "- What is currently being worked on\n" +
            "- Which files are being modified\n" +
            "- What needs to be done next\n" +
            "- Key user requests, constraints, or preferences that should persist\n" +
            "- Important technical decisions and why they were made\n\n" +
            "Your summary should be comprehensive enough to provide context but concise enough to be quickly understood.";

    private static final String PROMPT_ZH = // 中文提示词：对话摘要生成规则
            "你是一个负责总结对话的 AI 助手。\n\n" +
            "被要求总结时，提供一个详细但简洁的对话摘要。\n" +
            "重点关注有助于继续对话的信息，包括:\n" +
            "- 完成了什么\n" +
            "- 当前正在做什么\n" +
            "- 正在修改哪些文件\n" +
            "- 接下来需要做什么\n" +
            "- 应持续关注的用户请求、约束或偏好\n" +
            "- 重要技术决策及其原因\n\n" +
            "你的摘要应足够全面以提供上下文，但也要足够简洁以便快速理解。";

    /** 构建内置运行时 Agent */
    public static Agent build() {
        String lang = AgentRTProp.INSTANCE.getLanguage();
        return Agent.of(AgentInfo.builder()
                .name("summary")
                .description("Internal agent for computing session summaries")
                .mode("primary")
                .native_(true)
                .hidden(true)
                .prompt("zh".equals(lang) ? PROMPT_ZH : PROMPT_EN)
                .options(Map.of())
                .tools(ToolsPolicy.builder()
                        .allow(List.of())
                        .deny(List.of("*"))
                        .ask(List.of())
                        .build())
                .mcp(McpPolicy.builder()
                        .allow(List.of())
                        .deny(List.of())
                        .ask(List.of())
                        .build())
                .skills(SkillsPolicy.builder()
                        .allow(List.of())
                        .deny(List.of("*"))
                        .ask(List.of())
                        .build())
                .a2ui(A2uiPolicy.builder()
                        .allow(List.of())
                        .deny(List.of("*"))
                        .ask(List.of())
                        .build())
                .build());
    }
}