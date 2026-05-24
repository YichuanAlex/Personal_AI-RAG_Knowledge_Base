package com.winning.ihs.agentrt.core.mcpsdk;

/** MCP 提示信息 record — 描述 MCP 提示模板的唯一标识、原始名称、所属客户端和功能说明 */
public record McpPromptInfo(String key, String originalName, String clientName, String description) {}