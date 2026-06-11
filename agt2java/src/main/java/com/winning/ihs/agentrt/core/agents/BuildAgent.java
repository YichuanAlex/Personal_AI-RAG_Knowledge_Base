package com.winning.ihs.agentrt.core.agents;

import com.winning.ihs.agentrt.core.config.AgentRTProp;

import java.util.List;
import java.util.Map;

/**
 * build 智能体定义 — mirrors TS AgentDefaults.buildBuild() 1:1。
 *
 * 默认构建智能体，全权限执行工具，question 和 plan_enter 显式 allow。
 */
public class BuildAgent {

    private static final String DISPLAY_NAME_EN = "Build"; // 英文显示名称
    private static final String DISPLAY_NAME_ZH = "构建"; // 中文显示名称

    private static final String PROMPT_EN = ""; // 英文提示词（空，使用默认）
    private static final String PROMPT_ZH = ""; // 中文提示词（空，使用默认）

    /** 构建 AgentInfo */
    public static AgentInfo build() {
        String lang = AgentRTProp.INSTANCE.getLanguage();
        return AgentInfo.builder()
                .name("build")
                .displayName("zh".equals(lang) ? DISPLAY_NAME_ZH : DISPLAY_NAME_EN)
                .description("The default agent. Executes tools based on configured permissions.")
                .mode("primary")
                .native_(true)
                .hidden(false)
                .prompt("zh".equals(lang) ? PROMPT_ZH : PROMPT_EN)
                .options(Map.of())
                .tools(ToolsPolicy.builder()
                        .allow(List.of("*"))
                        .deny(List.of())
                        .ask(List.of())
                        .build())
                .mcp(McpPolicy.builder()
                        .allow(Map.of("*", List.of("*")))
                        .deny(Map.of())
                        .ask(Map.of())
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
                .build();
    }
}