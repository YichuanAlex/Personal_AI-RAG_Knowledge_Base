package com.winning.ihs.agentrt.chat.core;

import java.util.Set;

/** 单族工具（MCP / CLI / Rest）解析结果。 */
public record ToolFamilyResolution(int toolCount, boolean searchMode, Set<String> injectedToolNames) {

    public static ToolFamilyResolution empty() {
        return new ToolFamilyResolution(0, false, Set.of());
    }
}
