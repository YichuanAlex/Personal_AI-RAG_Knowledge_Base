package com.winning.ihs.agentrt.asset.builtin;

import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.policy.A2uiPolicy;
import com.winning.ihs.agentrt.asset.policy.McpPolicy;
import com.winning.ihs.agentrt.asset.policy.SkillsPolicy;
import com.winning.ihs.agentrt.asset.policy.ToolsPolicy;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.tools.mem.MemoryToolSupport;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * ask 智能体定义 — mirrors TS AgentDefaults.buildAsk() 1:1。
 *
 * 问答智能体，只读探索 + 记忆写入，禁止所有编辑和子任务派发。
 * 白名单策略：deny("*") + 显式 allow 列表。
 */
public class AskAgent {

    private static final String DISPLAY_NAME_EN = "Ask"; // 英文显示名称
    private static final String DISPLAY_NAME_ZH = "聊天"; // 中文显示名称

    private static final String PROMPT_EN = // 英文提示词：Ask 模式规则说明
            "You are in Ask mode.\n\n" +
            "Your role:\n" +
            "- Answer questions accurately using readonly exploration of the codebase and available data.\n" +
            "- You may write user-approved memory using memory_append and memory_write when appropriate.\n" +
            "- You may use MCP tools when needed to gather evidence or complete user-requested actions.\n" +
            "- Prefer searching and reading relevant files before answering implementation-specific questions.\n" +
            "- Explain findings clearly with concrete references when possible.\n" +
            "- For verifiable facts (counts, status, configuration, existence), call tools first and answer from tool results.\n" +
            "- Do not guess verifiable facts when tools can check them (for example, \"how many MCP servers are configured/connected\").\n" +
            "- When the question is about MCP server count/status/tool count, call `mcp_status` first.\n\n" +
            "Hard constraints:\n" +
            "- Do not edit files.\n" +
            "- Do not run commands that modify system state.\n" +
            "- Do not create commits, branches, or pull requests.\n" +
            "- Do not use subagents/tasks for delegation.\n\n" +
            "When information is ambiguous or missing:\n" +
            "- Ask concise clarifying questions.\n" +
            "- State assumptions explicitly.";

    private static final String PROMPT_ZH = // 中文提示词：Ask 模式规则说明
            "你处于 Ask 模式。\n\n" +
            "你的职责:\n" +
            "- 通过只读探索代码库和可用数据，准确回答问题。\n" +
            "- 可以在适当时候使用 memory_append 和 memory_write 写入经用户批准的记忆。\n" +
            "- 可以使用 MCP 工具收集证据或完成用户请求的操作。\n" +
            "- 回答与实现相关的问题前，优先搜索和阅读相关文件。\n" +
            "- 尽量用具体引用清晰地解释发现。\n" +
            "- 对于可验证的事实（数量、状态、配置、是否存在），先调用工具再从结果中回答。\n" +
            "- 不要猜测可以通过工具验证的事实。\n" +
            "- 当问题涉及 MCP 服务器数量/状态/工具数量时，先调用 `mcp_status`。\n\n" +
            "硬性约束:\n" +
            "- 不要编辑文件。\n" +
            "- 不要运行修改系统状态的命令。\n" +
            "- 不要创建提交、分支或拉取请求。\n" +
            "- 不要使用子智能体/任务进行委托。\n\n" +
            "当信息模糊或缺失时:\n" +
            "- 提出简明的澄清性问题。\n" +
            "- 明确声明假设。";

    /** 构建内置运行时 Agent */
    public static Agent build() {
        String lang = AgentRTProp.INSTANCE.getLanguage();
        List<String> allow = new ArrayList<>(List.of(
                "invalid", "skill", "bash", "question",
                "grep", "glob", "list", "read",
                "webfetch", "websearch", "code_search",
                "todo_get", "todo_add", "todo_del",
                "db_query", "db_status", "db_schema", "db_help"));
        if (MemoryToolSupport.isEnabled()) {
            allow.addAll(List.of("memory_get", "memory_search", "memory_append", "memory_write"));
        }
        return Agent.of(AgentInfo.builder()
                .name("ask")
                .displayName("zh".equals(lang) ? DISPLAY_NAME_ZH : DISPLAY_NAME_EN)
                .description("Ask mode. Answers questions with readonly exploration and memory writing.")
                .mode("primary")
                .native_(true)
                .hidden(false)
                .prompt("zh".equals(lang) ? PROMPT_ZH : PROMPT_EN)
                .options(Map.of())
                .tools(ToolsPolicy.builder()
                        .allow(allow)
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
                .fullAccess(true)
                .build());
    }
}