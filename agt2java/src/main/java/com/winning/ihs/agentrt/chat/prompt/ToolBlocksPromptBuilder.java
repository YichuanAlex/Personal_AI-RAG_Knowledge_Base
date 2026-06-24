package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;

/** tool discovery / usage 分支 — unified search 与 direct 模式互斥。 */
final class ToolBlocksPromptBuilder extends AbsSysPromptBuilder {

    static final ToolBlocksPromptBuilder INSTANCE = new ToolBlocksPromptBuilder();

    private ToolBlocksPromptBuilder() {
        super("tool-blocks");
    }

    @Override
    public String build(SysPromptContext ctx) {
        AgentInfo agent = ctx.agent();
        if (ToolSearchPromptSupport.isUnifiedToolSearchActive(agent)) {
            StringBuilder sb = new StringBuilder();
            appendIfPresent(sb, ToolSearchPromptBuilder.TOOL_DISCOVERY.buildOrEmpty(ctx));
            appendIfPresent(sb, ToolSearchPromptBuilder.DEFERRED_CATALOG.buildOrEmpty(ctx));
            return sb.toString();
        }
        StringBuilder sb = new StringBuilder();
        appendIfPresent(sb, McpPromptBuilder.USAGE.buildOrEmpty(ctx));
        appendIfPresent(sb, RestPromptBuilder.USAGE.buildOrEmpty(ctx));
        return sb.toString();
    }
}
