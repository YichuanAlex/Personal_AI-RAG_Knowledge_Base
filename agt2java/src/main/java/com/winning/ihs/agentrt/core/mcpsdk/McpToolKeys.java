package com.winning.ihs.agentrt.core.mcpsdk;

import java.util.Collection;

/**
 * MCP 运行时工具 ID 规则：{@code sanitize(server) + "_" + sanitize(tool)}。
 * 服务器名含连字符时（如 {@code mdt-clinical}），前缀为 {@code mdt_clinical_}。
 */
public final class McpToolKeys {

    private McpToolKeys() {
    }

    public static String sanitize(String name) {
        if (name == null) {
            return "";
        }
        return name.replaceAll("[^a-zA-Z0-9]", "_");
    }

    public static String runtimePrefix(String serverName) {
        return sanitize(serverName) + "_";
    }

    public static boolean belongsToServer(String runtimeToolId, String serverName) {
        if (runtimeToolId == null || serverName == null || serverName.isBlank()) {
            return false;
        }
        return runtimeToolId.startsWith(runtimePrefix(serverName));
    }

    /** 在已知 server 名集合中解析 runtime tool id 所属 server（最长前缀匹配）。 */
    public static String resolveServerName(String runtimeToolId, Collection<String> configuredServerNames) {
        if (runtimeToolId == null || runtimeToolId.isBlank()) {
            return "";
        }
        String best = "";
        if (configuredServerNames != null) {
            for (String server : configuredServerNames) {
                if (server == null || server.isBlank()) {
                    continue;
                }
                if (belongsToServer(runtimeToolId, server) && server.length() > best.length()) {
                    best = server;
                }
            }
        }
        if (!best.isEmpty()) {
            return best;
        }
        int underscore = runtimeToolId.indexOf('_');
        if (underscore > 0) {
            return runtimeToolId.substring(0, underscore);
        }
        return runtimeToolId;
    }
}
