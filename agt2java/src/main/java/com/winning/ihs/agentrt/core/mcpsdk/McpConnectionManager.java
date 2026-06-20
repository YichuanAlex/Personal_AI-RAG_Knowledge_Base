package com.winning.ihs.agentrt.core.mcpsdk;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.config.McpConfig;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientSseClientTransport;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.client.transport.ServerParameters;
import io.modelcontextprotocol.client.transport.StdioClientTransport;
import io.modelcontextprotocol.json.jackson2.JacksonMcpJsonMapperSupplier;
import io.modelcontextprotocol.spec.McpClientTransport;
import io.modelcontextprotocol.spec.McpSchema;

import java.net.URI;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * MCP 连接管理器 — 处理底层 MCP 客户端连接操作。
 * 从 McpClientService 中提取的独立类，负责创建本地 Stdio 和远程 HTTP/SSE 连接。
 * 支持优先 StreamableHTTP、失败回退 SSE 的连接策略。
 */
public class McpConnectionManager {

    private static final Logger log = LoggerFactory.getLogger(McpConnectionManager.class);

    private final Map<String, McpSyncClient> clients;

    McpConnectionManager(Map<String, McpSyncClient> clients) {
        this.clients = clients;
    }

    /**
     * 连接本地 Stdio MCP 服务端 — 通过标准输入/输出管道与子进程通信。
     */
    public McpSyncClient connectLocal(String name, McpConfig config) {
        List<String> command = config.getCommand();
        if (command == null || command.isEmpty()) {
            throw new IllegalArgumentException("MCP local server requires command: " + name);
        }

        String cmd = command.get(0);
        List<String> args = command.size() > 1 ? command.subList(1, command.size()) : List.of();

        // 构建服务端参数 — 合并系统环境变量与配置环境变量
        Map<String, String> env = new HashMap<>(System.getenv());
        env.putAll(config.getEnvironment());

        ServerParameters params = ServerParameters.builder(cmd)
                .args(args)
                .env(env)
                .build();

        StdioClientTransport transport = new StdioClientTransport(params, new JacksonMcpJsonMapperSupplier().get());
        // 将 stderr 输出转发到日志
        transport.setStdErrorHandler(line -> log.warn("[MCP:{} stderr] {}", name, line));

        int timeout = config.getTimeout() > 0 ? config.getTimeout() : 30000;
        Duration initTimeout = Duration.ofMillis(Math.max(timeout, 60_000));

        McpSyncClient client = McpClient.sync(transport)
                .requestTimeout(Duration.ofMillis(timeout))
                .initializationTimeout(initTimeout)
                .capabilities(new McpSchema.ClientCapabilities(
                        null, // experimental
                        new McpSchema.ClientCapabilities.RootCapabilities(true), // roots with listChanged
                        null, null))
                .clientInfo(new McpSchema.Implementation("agentrt", "0.1.0"))
                .toolsChangeConsumer(tools -> {
                    log.info("MCP client {} tools changed", name);
                    McpClientService.broadcast("mcp.tools_changed", Map.of("name", name));
                })
                .build();

        client.initialize();
        log.info("MCP local server {} connected (command: {})", name, cmd);
        return client;
    }

    /**
     * 连接远程 HTTP/SSE MCP 服务端 — 优先 StreamableHTTP 协议，失败自动回退 SSE。
     */
    public McpSyncClient connectRemote(String name, McpConfig config) {
        String url = config.getUrl();
        if (url == null || url.isEmpty()) {
            throw new IllegalArgumentException("MCP remote server requires url: " + name);
        }

        int timeout = config.getTimeout() > 0 ? config.getTimeout() : 30000;

        // Try StreamableHTTP first (newer protocol), then SSE as fallback
        McpSyncClient client = tryConnectRemote(name, url, config, timeout);
        log.info("MCP remote server {} connected (url: {})", name, url);
        return client;
    }

    /**
     * 尝试连接远程 MCP 服务端 — 阶段1 优先 StreamableHTTP，阶段2 回退 SSE。
     */
    McpSyncClient tryConnectRemote(String name, String url, McpConfig config, int timeout) {
        RemoteTransportTarget target = resolveRemoteTransportTarget(url);

        // 阶段1：尝试 StreamableHTTP 传输（更新的 MCP 协议）
        try {
            HttpClientStreamableHttpTransport.Builder transportBuilder =
                    HttpClientStreamableHttpTransport.builder(target.baseUri())
                            .endpoint(target.relativeEndpoint());
            applyRemoteHeaders(transportBuilder, config);
            transportBuilder.connectTimeout(Duration.ofMillis(timeout));

            McpSyncClient client = buildSyncClient(transportBuilder.build(), name, timeout);
            client.initialize();
            log.info("MCP remote server {} connected via StreamableHTTP", name);
            return client;
        } catch (Exception e) {
            log.warn("StreamableHTTP connection failed for MCP {}: {}, trying SSE fallback", name, e.getMessage());
        }

        // 阶段2：尝试 SSE 传输作为回退（旧版 MCP 协议）
        try {
            HttpClientSseClientTransport.Builder transportBuilder =
                    HttpClientSseClientTransport.builder(target.baseUri())
                            .sseEndpoint(target.relativeEndpoint());
            applyRemoteHeaders(transportBuilder, config);
            transportBuilder.connectTimeout(Duration.ofMillis(timeout));

            McpSyncClient client = buildSyncClient(transportBuilder.build(), name, timeout);
            client.initialize();
            log.info("MCP remote server {} connected via SSE", name);
            return client;
        } catch (Exception e) {
            throw new RuntimeException("Both StreamableHTTP and SSE connections failed for MCP " + name, e);
        }
    }

    /**
     * MCP Java SDK 默认 endpoint 为 {@code /mcp}，会对 baseUri 做 {@code resolve("/mcp")}，
     * 从而丢掉 {@code ?token=} 等 query（Cursor / mcp.json 写法不受影响）。将 path+query 拆到 endpoint。
     */
    static RemoteTransportTarget resolveRemoteTransportTarget(String url) {
        URI uri = URI.create(url);
        String path = uri.getPath();
        if (path != null && !path.isBlank() && !"/".equals(path)) {
            String endpoint = path;
            String query = uri.getRawQuery();
            if (query != null && !query.isBlank()) {
                endpoint = endpoint + "?" + query;
            }
            String authority = uri.getRawAuthority();
            String baseUri = uri.getScheme() + "://" + authority;
            return new RemoteTransportTarget(baseUri, endpoint);
        }
        return new RemoteTransportTarget(url, "/mcp");
    }

    private static void applyRemoteHeaders(
            HttpClientStreamableHttpTransport.Builder transportBuilder, McpConfig config) {
        if (config.getHeaders() != null && !config.getHeaders().isEmpty()) {
            transportBuilder.customizeRequest(rb -> config.getHeaders().forEach(rb::header));
        }
    }

    private static void applyRemoteHeaders(
            HttpClientSseClientTransport.Builder transportBuilder, McpConfig config) {
        if (config.getHeaders() != null && !config.getHeaders().isEmpty()) {
            transportBuilder.customizeRequest(rb -> config.getHeaders().forEach(rb::header));
        }
    }

    record RemoteTransportTarget(String baseUri, String relativeEndpoint) {}

    /**
     * 构建通用 McpSyncClient — 统一处理 SSE 和 StreamableHTTP 的公共配置。
     * MCP SDK 0.16.0 的两种传输不共享统一接口，因此使用 instanceof 分支，
     * 但公共的 capabilities/clientInfo/requestTimeout 配置已提取为常量避免重复。
     */
    McpSyncClient buildSyncClient(McpClientTransport transport, String name, int timeout) {
        Duration requestTimeout = Duration.ofMillis(timeout);
        Duration initTimeout = Duration.ofMillis(Math.max(timeout, 60_000));
        McpClient.SyncSpec spec = McpClient.sync(transport)
                .requestTimeout(requestTimeout)
                .initializationTimeout(initTimeout)
                .capabilities(new McpSchema.ClientCapabilities(
                        null, // experimental
                        new McpSchema.ClientCapabilities.RootCapabilities(true), // roots with listChanged
                        null, null))
                .clientInfo(new McpSchema.Implementation("agentrt", "0.1.0"))
                .toolsChangeConsumer(tools -> {
                    log.info("MCP client {} tools changed", name);
                    McpClientService.broadcast("mcp.tools_changed", Map.of("name", name));
                });

        return spec.build();
    }

    /**
     * 关闭并移除指定名称的客户端连接 — 优雅关闭并从映射中移除。
     */
    void disconnectInternal(String name) {
        McpSyncClient client = clients.remove(name);
        if (client != null) {
            try {
                client.closeGracefully();
            } catch (Exception e) {
                log.warn("Error closing MCP client {}: {}", name, e.getMessage());
            }
        }
    }
}