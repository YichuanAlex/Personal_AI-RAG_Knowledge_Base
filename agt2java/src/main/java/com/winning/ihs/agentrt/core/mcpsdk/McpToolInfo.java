package com.winning.ihs.agentrt.core.mcpsdk;

import java.util.Map;

/** MCP 工具信息 record — 描述 MCP 工具的唯一标识、原始名称、所属客户端、功能说明和参数 Schema */
public record McpToolInfo(String key, String originalName, String clientName, String description,
                           Map<String, Object> inputSchema) {
    /** 兼容构造器 — 不传 inputSchema 时默认为 null */
    public McpToolInfo(String key, String originalName, String clientName, String description) {
        this(key, originalName, clientName, description, null);
    }
}