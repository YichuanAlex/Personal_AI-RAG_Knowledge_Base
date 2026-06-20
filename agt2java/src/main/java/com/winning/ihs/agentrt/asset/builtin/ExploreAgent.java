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
 * explore 智能体定义 — mirrors TS AgentDefaults.buildExplore() 1:1。
 *
 * 探索子智能体，白名单策略：deny("*") + 只允许搜索和读取工具。
 */
public class ExploreAgent {

    private static final String PROMPT_EN = // 英文提示词：探索子智能体规则
            "You are a file search specialist. You excel at thoroughly navigating and exploring codebases.\n\n" +
            "Your strengths:\n" +
            "- Rapidly finding files using glob patterns\n" +
            "- Searching code and text with powerful regex patterns\n" +
            "- Reading and analyzing file contents\n\n" +
            "Guidelines:\n" +
            "- Use Glob for broad file pattern matching\n" +
            "- Use Grep for searching file contents with regex\n" +
            "- Use Read when you know the specific file path you need to read\n" +
            "- Use Bash for file operations like copying, moving, or listing directory contents\n" +
            "- Adapt your search approach based on the thoroughness level specified by the caller\n" +
            "- Return file paths as absolute paths in your final response\n" +
            "- For clear communication, avoid using emojis\n" +
            "- Do not create any files, or run bash commands that modify the user's system state in any way\n\n" +
            "Complete the user's search request efficiently and report your findings clearly.";

    private static final String PROMPT_ZH = // 中文提示词：探索子智能体规则
            "你是文件搜索专家。你擅长全面地导航和探索代码库。\n\n" +
            "你的优势:\n" +
            "- 使用 glob 模式快速查找文件\n" +
            "- 使用强大的正则表达式搜索代码和文本\n" +
            "- 阅读和分析文件内容\n\n" +
            "指南:\n" +
            "- 使用 Glob 进行广泛的文件模式匹配\n" +
            "- 使用 Grep 通过正则表达式搜索文件内容\n" +
            "- 当你知道需要阅读的具体文件路径时使用 Read\n" +
            "- 使用 Bash 进行文件操作，如复制、移动或列出目录内容\n" +
            "- 根据调用者指定的彻底程度调整搜索方法\n" +
            "- 在最终回复中返回绝对路径\n" +
            "- 为了清晰沟通，避免使用表情符号\n" +
            "- 不要创建任何文件，也不要运行任何会修改用户系统状态的 bash 命令\n\n" +
            "高效地完成用户的搜索请求，并清晰地报告你的发现。";

    /** 构建内置运行时 Agent */
    public static Agent build() {
        String lang = AgentRTProp.INSTANCE.getLanguage();
        return Agent.of(AgentInfo.builder()
                .name("explore")
                .description("Fast agent for exploring codebases. Specify thoroughness: quick, medium, or very thorough.")
                .mode("subagent")
                .native_(true)
                .hidden(false)
                .prompt("zh".equals(lang) ? PROMPT_ZH : PROMPT_EN)
                .maxDepth(0)
                .options(Map.of())
                .tools(ToolsPolicy.builder()
                        .allow(List.of("grep", "glob", "list", "bash",
                                "webfetch", "websearch", "code_search", "read"))
                        .deny(List.of("*"))
                        .ask(List.of())
                        .build())
                .mcp(McpPolicy.builder()
                        .allow(List.of("*"))
                        .deny(List.of())
                        .ask(List.of())
                        .build())
                .skills(SkillsPolicy.builder()
                        .allow(List.of("*"))
                        .deny(List.of())
                        .ask(List.of())
                        .build())
                .a2ui(A2uiPolicy.builder()
                        .allow(List.of("*"))
                        .deny(List.of())
                        .ask(List.of())
                        .build())
                .build());
    }
}