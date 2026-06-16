package com.winning.ihs.agentrt.chat.tools;

/** MCP / CLI / Rest 三族解析结果汇总。 */
public record ResolveFamilies(
        ToolFamilyResolution mcp,
        ToolFamilyResolution cli,
        ToolFamilyResolution rest) {
}
