package com.winning.ihs.agentrt.tools.srch;

/** 外部工具族 — REST / MCP / CLI */
public enum ToolFamily {
    REST("rest", "rest_call", "rest_help"),
    MCP("mcp", "mcp_call", "mcp_help"),
    CLI("cli", "cli_tool", "cli_tool");

    private final String id;
    private final String invokeTool;
    private final String helpTool;

    ToolFamily(String id, String invokeTool, String helpTool) {
        this.id = id;
        this.invokeTool = invokeTool;
        this.helpTool = helpTool;
    }

    public String id() { return id; }
    public String invokeTool() { return invokeTool; }
    public String helpTool() { return helpTool; }

    public static ToolFamily parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalized = raw.trim().toLowerCase();
        for (ToolFamily family : values()) {
            if (family.id.equals(normalized)) {
                return family;
            }
        }
        return null;
    }
}
