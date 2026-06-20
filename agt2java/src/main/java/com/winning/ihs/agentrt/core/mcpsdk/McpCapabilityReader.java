package com.winning.ihs.agentrt.core.mcpsdk;

import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.stream.Collectors;

/**
 * MCP 能力 RPC 读取 — 统一处理 tools / prompts / resources 的 list 调用与错误分类。
 * 不包含缓存、状态或重连逻辑。
 */
final class McpCapabilityReader {

    private static final Logger log = LoggerFactory.getLogger(McpCapabilityReader.class);

    private McpCapabilityReader() {
    }

    static List<McpSchema.Tool> listTools(McpSyncClient client) throws Exception {
        return client.listTools().tools();
    }

    static List<String> listPromptNames(McpSyncClient client, String serverName) {
        try {
            return client.listPrompts().prompts().stream()
                    .map(McpSchema.Prompt::name)
                    .collect(Collectors.toList());
        } catch (Exception e) {
            if (isOptionalCapabilityUnavailable(e)) {
                log.debug("MCP server {} does not expose prompts: {}", serverName, e.getMessage());
            } else {
                log.warn("Failed to list prompts for MCP server {}: {}", serverName, e.getMessage());
            }
            return List.of();
        }
    }

    static List<String> listResourceNames(McpSyncClient client, String serverName) {
        try {
            return client.listResources().resources().stream()
                    .map(McpSchema.Resource::name)
                    .collect(Collectors.toList());
        } catch (Exception e) {
            if (isOptionalCapabilityUnavailable(e)) {
                log.debug("MCP server {} does not expose resources: {}", serverName, e.getMessage());
            } else {
                log.warn("Failed to list resources for MCP server {}: {}", serverName, e.getMessage());
            }
            return List.of();
        }
    }

    /**
     * prompts/resources 为 MCP 可选能力；服务端未实现时不视为断线。
     */
    static boolean isOptionalCapabilityUnavailable(Exception e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            String msg = t.getMessage();
            if (msg == null || msg.isBlank()) {
                continue;
            }
            String lower = msg.toLowerCase();
            if (lower.contains("method not found")
                    || lower.contains("prompts/list")
                    || lower.contains("resources/list")
                    || lower.contains("missing handler for request type")) {
                return true;
            }
        }
        return false;
    }

    /**
     * listTools 等核心能力失败时，是否应按 transport 断线处理。
     */
    static boolean isLikelyTransportFailure(Exception e) {
        if (e == null) {
            return false;
        }
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof javax.net.ssl.SSLException) {
                return true;
            }
            String msg = t.getMessage();
            if (msg == null || msg.isBlank()) {
                continue;
            }
            String lower = msg.toLowerCase();
            if (lower.contains("connection refused")
                    || lower.contains("connectexception")
                    || lower.contains("failed to send message")
                    || lower.contains("connection reset")
                    || lower.contains("broken pipe")
                    || lower.contains("channel")
                    || lower.contains("sslhandshake")
                    || lower.contains("handshake")
                    || lower.contains("timed out")
                    || lower.contains("timeout")) {
                return true;
            }
        }
        return false;
    }
}
