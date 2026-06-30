package com.winning.ihs.agentrt.mcp.conn;

import java.util.Set;

/** 内置 MCP Server 标识 — 与 dgspace/system/mcp/mcp.yaml 中 key 一致。 */
public final class BuiltinMcpIds {

    public static final String TDX = "tdx";
    public static final String IMG = "img";
    public static final String TFS = "tfs";
    public static final String MAIL = "mail";

    public static final Set<String> ALL = Set.of(TDX, IMG, TFS, MAIL);

    private BuiltinMcpIds() {
    }

    public static boolean isBuiltin(String serverId) {
        return serverId != null && ALL.contains(serverId.trim());
    }

    public static String endpointPath(String serverId) {
        return "/mcp/" + serverId.trim();
    }
}
