package com.winning.ihs.agentrt.mcp.server;

import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.server.McpStatelessServerFeatures;
import io.modelcontextprotocol.server.McpStatelessSyncServer;
import io.modelcontextprotocol.spec.McpSchema;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class BuiltinMcpSvrRegistry {

    private static final ConcurrentHashMap<String, McpStatelessSyncServer> SERVERS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Map<String, McpStatelessServerFeatures.SyncToolSpecification>> TOOLS =
            new ConcurrentHashMap<>();

    private BuiltinMcpSvrRegistry() {
    }

    public static void register(String serverId, McpStatelessSyncServer server,
                                List<McpStatelessServerFeatures.SyncToolSpecification> tools) {
        SERVERS.put(serverId, server);
        Map<String, McpStatelessServerFeatures.SyncToolSpecification> byName = new LinkedHashMap<>();
        for (McpStatelessServerFeatures.SyncToolSpecification spec : tools) {
            byName.put(spec.tool().name(), spec);
        }
        TOOLS.put(serverId, Map.copyOf(byName));
    }

    public static boolean isRegistered(String serverId) {
        return SERVERS.containsKey(serverId);
    }

    /** 返回某内置 MCP 的全部工具规格（按工具名索引，不可变视图）。 */
    public static Map<String, McpStatelessServerFeatures.SyncToolSpecification> toolsOf(String serverId) {
        return TOOLS.getOrDefault(serverId, Map.of());
    }

    public static McpSchema.CallToolResult callTool(String serverId, String toolName, Map<String, Object> arguments) {
        Map<String, McpStatelessServerFeatures.SyncToolSpecification> byName = TOOLS.get(serverId);
        if (byName == null) {
            throw new IllegalArgumentException("Builtin MCP server not registered: " + serverId);
        }
        McpStatelessServerFeatures.SyncToolSpecification spec = byName.get(toolName);
        if (spec == null) {
            throw new IllegalArgumentException("Tool not found on builtin MCP " + serverId + ": " + toolName);
        }
        McpSchema.CallToolRequest request = new McpSchema.CallToolRequest(toolName, arguments);
        return spec.callHandler().apply(McpTransportContext.EMPTY, request);
    }
}
