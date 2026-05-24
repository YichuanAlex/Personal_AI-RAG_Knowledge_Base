package com.winning.ihs.agentrt.core.mcpsdk;

/** MCP 工具信息 record — 描述 MCP 工具的唯一标识、原始名称、所属客户端和功能说明 */
public record McpToolInfo(String key, String originalName, String clientName, String description) {}