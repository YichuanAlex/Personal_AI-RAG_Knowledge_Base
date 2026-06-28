package com.winning.ihs.agentrt.chat.prompt;

import java.util.List;

/** 系统提示片段注册表 — 顶层与 context 子片段顺序。 */
final class SysPromptRegistry {

    static final List<ItfSysPromptBuilder> ENV = List.of(
            EnvPromptBuilder.BLOCK,
            DgSpacePromptBuilder.INSTANCE
    );

    static final List<ItfSysPromptBuilder> TOP_LEVEL = List.of(
            IdentityPromptBuilder.IDENTITY,
            LanguagePromptBuilder.INSTANCE,
            EnvPromptBuilder.INSTANCE,
            InstructionsLoader.INSTANCE,
            ContextPromptBuilder.INSTANCE,
            GroupPromptBuilder.INSTANCE,
            A2uiPromptBuilder.INSTANCE,
            JobPromptBuilder.INSTANCE
    );

    static final List<ItfSysPromptBuilder> CONTEXT = List.of(
            IdentityPromptBuilder.AGENT_GUARD,
            ToolBlocksPromptBuilder.INSTANCE,
            ToolSearchRouteBuilder.CAPABILITY_ROUTING,
            RestPromptBuilder.CONTEXT,
            DbPromptBuilder.INSTANCE,
            PatientCtxPromptBuilder.INSTANCE,
            SkillsPromptBuilder.INSTANCE,
            McpPromptBuilder.INVENTORY,
            RestPromptBuilder.INVENTORY
    );

    private SysPromptRegistry() {
    }
}
