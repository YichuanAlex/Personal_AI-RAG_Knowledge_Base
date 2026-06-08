package com.winning.ihs.agentrt.chat.core;

import org.springframework.ai.tool.ToolCallback;

import java.util.List;

/** ToolResolver 解析结果 — 含回调列表及 MCP 模式元数据，供 SystemPromptBuilder 复用 */
public record ToolResolveResult(
        List<ToolCallback> callbacks,
        int mcpToolCount,
        boolean mcpSearchMode) {
}
