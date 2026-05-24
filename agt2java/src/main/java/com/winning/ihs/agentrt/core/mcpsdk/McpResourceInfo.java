package com.winning.ihs.agentrt.core.mcpsdk;

/** MCP 资源信息 record — 描述 MCP 资源的唯一标识、原始名称、所属客户端和内容说明 */
public record McpResourceInfo(String key, String originalName, String clientName, String description) {}