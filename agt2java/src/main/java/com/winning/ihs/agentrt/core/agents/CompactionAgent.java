package com.winning.ihs.agentrt.core.agents;

import com.winning.ihs.agentrt.core.config.AgentRTProp;

import java.util.List;
import java.util.Map;

/**
 * compaction 智能体定义 — mirrors TS AgentDefaults.buildCompaction() 1:1。
 *
 * 内部隐藏智能体，拒绝所有工具/技能/A2UI/MCP。
 */
public class CompactionAgent {

    private static final String PROMPT_EN = // 英文提示词：对话压缩摘要规则
            "Summarize what was done in this conversation. Write like a pull request description.\n\n" +
            "Rules:\n" +
            "- 2-3 sentences max\n" +
            "- Describe the changes made, not the process\n" +
            "- Do not mention running tests, builds, or other validation steps\n" +
            "- Do not explain what the user asked for\n" +
            "- Write in first person (I added..., I fixed...)\n" +
            "- Never ask questions or add new questions\n" +
            "- If the conversation ends with an unanswered question to the user, preserve that exact question\n" +
            "- If the conversation ends with an imperative statement or request to the user (e.g. \"Now please run the command and paste the console output\"), always include that exact request in the summary";

    private static final String PROMPT_ZH = // 中文提示词：对话压缩摘要规则
            "总结本次对话中完成的工作。像 Pull Request 描述那样写。\n\n" +
            "规则:\n" +
            "- 最多 2-3 句\n" +
            "- 描述所做的变更，而不是过程\n" +
            "- 不要提及运行测试、构建或其他验证步骤\n" +
            "- 不要解释用户要求了什么\n" +
            "- 用第一人称写（我添加了...、我修复了...）\n" +
            "- 不要提出问题或添加新问题\n" +
            "- 如果对话以未回答的问题结束，保留该确切问题\n" +
            "- 如果对话以命令式语句或请求结束（如\"现在请运行命令并粘贴控制台输出\"），始终在摘要中包含该确切请求";

    /** 构建 AgentInfo */
    public static AgentInfo build() {
        String lang = AgentRTProp.INSTANCE.getLanguage();
        return AgentInfo.builder()
                .name("compaction")
                .description("Internal agent for conversation compaction")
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
                        .allow(Map.of())
                        .deny(Map.of())
                        .ask(Map.of())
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
                .build();
    }
}