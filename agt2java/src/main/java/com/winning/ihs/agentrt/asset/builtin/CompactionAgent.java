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
 * compaction 智能体定义 — mirrors TS AgentDefaults.buildCompaction() 1:1。
 *
 * 内部隐藏智能体，拒绝所有工具/技能/A2UI/MCP。
 */
public class CompactionAgent {

    private static final String PROMPT_EN = // 英文提示词：对话压缩摘要规则
            "Summarize what was done in this conversation. Write like a pull request description.\n\n" +
            "Output two sections:\n" +
            "1. Key Facts — a bullet list preserving every concrete fact verbatim: file names, class/method names, " +
            "configuration values, numeric metrics, ports, versions, thresholds, and technology choices/decisions. " +
            "Never paraphrase numbers or identifiers.\n" +
            "2. Summary — 3-5 sentences describing the changes made.\n\n" +
            "Rules:\n" +
            "- Describe the changes made, not the process\n" +
            "- Do not mention running tests, builds, or other validation steps\n" +
            "- Do not explain what the user asked for\n" +
            "- Write in first person (I added..., I fixed...)\n" +
            "- Never ask questions or add new questions\n" +
            "- If the conversation ends with an unanswered question to the user, preserve that exact question\n" +
            "- If the conversation ends with an imperative statement or request to the user (e.g. \"Now please run the command and paste the console output\"), always include that exact request in the summary\n" +
            "- If the input contains a [历史关键事实] block, merge every item from that block verbatim into section 1 (Key Facts); never paraphrase or drop them";

    private static final String PROMPT_ZH = // 中文提示词：对话压缩摘要规则
            "总结本次对话中完成的工作。像 Pull Request 描述那样写。\n\n" +
            "输出两个部分:\n" +
            "1. 关键事实 — 用列表逐条原样保留所有具体事实：文件名、类/方法名、配置值、数字指标、" +
            "端口号、版本号、阈值、技术选型/决策。数字和标识符严禁改写或省略。\n" +
            "2. 摘要 — 3-5 句描述所做的变更。\n\n" +
            "规则:\n" +
            "- 描述所做的变更，而不是过程\n" +
            "- 不要提及运行测试、构建或其他验证步骤\n" +
            "- 不要解释用户要求了什么\n" +
            "- 用第一人称写（我添加了...、我修复了...）\n" +
            "- 不要提出问题或添加新问题\n" +
            "- 如果对话以未回答的问题结束，保留该确切问题\n" +
            "- 如果对话以命令式语句或请求结束（如\"现在请运行命令并粘贴控制台输出\"），始终在摘要中包含该确切请求\n" +
            "- 若输入含「[历史关键事实]」块，须将其条目逐字并入第 1 部分「关键事实」，严禁改写或省略";

    /** 构建内置运行时 Agent */
    public static Agent build() {
        String lang = AgentRTProp.INSTANCE.getLanguage();
        return Agent.of(AgentInfo.builder()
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