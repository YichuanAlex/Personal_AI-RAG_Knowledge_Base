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
 * general 智能体定义 — mirrors TS AgentDefaults.buildGeneral() 1:1。
 *
 * 通用子智能体，默认全权限减去 todo_get/todo_add。
 * allow:["*"] + deny:["todo_get","todo_add"] = merge 语义。
 */
public class GeneralAgent {

    private static final String PROMPT_EN = ""; // 英文提示词（空，使用默认）
    private static final String PROMPT_ZH = ""; // 中文提示词（空，使用默认）

    /** 构建内置运行时 Agent */
    public static Agent build() {
        String lang = AgentRTProp.INSTANCE.getLanguage();
        return Agent.of(AgentInfo.builder()
                .name("general")
                .description("General-purpose agent for complex research and multi-step tasks; use for parallel work.")
                .mode("subagent")
                .native_(true)
                .hidden(false)
                .prompt("zh".equals(lang) ? PROMPT_ZH : PROMPT_EN)
                .maxDepth(0)
                .options(Map.of())
                .tools(ToolsPolicy.builder()
                        .allow(List.of("*"))
                        .deny(List.of("todo_get", "todo_add", "todo_del"))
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