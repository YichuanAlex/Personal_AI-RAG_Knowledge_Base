package com.winning.ihs.agentrt.mcp.conn;

import java.util.Map;

public record McpConnectorProfile(
        String id,
        String name,
        String description,
        Map<String, String> defaults,
        String url,
        String formType
) {
}
