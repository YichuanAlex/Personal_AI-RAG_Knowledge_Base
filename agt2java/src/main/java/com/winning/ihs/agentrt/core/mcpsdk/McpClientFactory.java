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
import io.modelcontextprotocol.spec.McpSchema;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
    * MCP 客户端工厂 — 创建 MCP 客户端实例
    * 根据配置创建不同类型的 MCP 客户端连接：本地 Stdio 和远程 HTTP（优先 StreamableHTTP，失败回退 SSE）
    * 支持两种连接方式：
    * - Stdio（本地子进程）— 通过标准输入/输出与 MCP 服务端通信
    * - HTTP/SSE/StreamableHTTP（远程）— 优先尝试 StreamableHTTP 协议，失败自动回退 SSE
    * 原 TS 版用 instanceof 分支处理两种 HTTP transport
    * Java 版统一用 Transport 接口，消除重复 builder 代码
 */
@Service
public class McpClientFactory {
    private static final Logger log = LoggerFactory.getLogger(McpClientFactory.class);

    private static final String CLIENT_NAME = "agentrt";       // MCP 客户端名称
    private static final String CLIENT_VERSION = "0.1.0";     // MCP 客户端版本号
    private static final McpSchema.ClientCapabilities CAPABILITIES = new McpSchema.ClientCapabilities(
            null, new McpSchema.ClientCapabilities.RootCapabilities(true), null, null); // 客户端能力声明（支持 roots listChanged）

    /**
        * 创建本地 Stdio MCP 客户端 — 通过标准输入/输出管道与本地子进程通信
        * 将系统环境变量与配置环境变量合并，设置 stderr 输出到日志
     */
    public McpSyncClient createLocal(String name, McpConfig config) {
        List<String> command = config.getCommand();
        if (command == null || command.isEmpty()) {
            throw new IllegalArgumentException("MCP local server requires command: " + name);
        }

        String cmd = command.get(0);                    // 主命令
        List<String> args = command.size() > 1 ? command.subList(1, command.size()) : List.of(); // 命令参数列表

        Map<String, String> env = new HashMap<>(System.getenv()); // 以系统环境变量为基础
        env.putAll(config.getEnvironment());                       // 合入配置指定的环境变量

        ServerParameters params = ServerParameters.builder(cmd)
                .args(args)
                .env(env)
                .build();

        StdioClientTransport transport = new StdioClientTransport(params, new JacksonMcpJsonMapperSupplier().get());
        transport.setStdErrorHandler(line -> log.warn("[MCP:{} stderr] {}", name, line)); // 将 stderr 输出转发到日志

        int timeout = config.getTimeout() > 0 ? config.getTimeout() : 30000; // 默认超时30秒

        McpSyncClient client = McpClient.sync(transport)
                .requestTimeout(Duration.ofMillis(timeout))
                .capabilities(CAPABILITIES)
                .clientInfo(new McpSchema.Implementation(CLIENT_NAME, CLIENT_VERSION))
                .build();

        client.initialize();
        log.info("MCP local server {} connected (command: {})", name, cmd);
        return client;
    }

    /**
        * 创建远程 MCP 客户端 — 优先 StreamableHTTP 协议，失败自动回退 SSE 协议
     */
    public McpSyncClient createRemote(String name, McpConfig config) {
        String url = config.getUrl();
        if (url == null || url.isEmpty()) {
            throw new IllegalArgumentException("MCP remote server requires url: " + name);
        }

        int timeout = config.getTimeout() > 0 ? config.getTimeout() : 30000; // 默认超时30秒

        // 阶段1：优先尝试 StreamableHTTP 协议（更新的 MCP 协议）
        try {
            HttpClientStreamableHttpTransport.Builder builder = HttpClientStreamableHttpTransport.builder(url);
            if (config.getHeaders() != null && !config.getHeaders().isEmpty()) {
                builder.customizeRequest(rb -> config.getHeaders().forEach(rb::header));
            }
            builder.connectTimeout(Duration.ofMillis(timeout));

            McpSyncClient client = buildSyncClient(builder.build(), timeout);
            client.initialize();
            log.info("MCP remote server {} connected via StreamableHTTP (url: {})", name, url);
            return client;
        } catch (Exception e) {
            log.info("StreamableHTTP failed for {}, falling back to SSE: {}", name, e.getMessage()); // StreamableHTTP 失败，回退 SSE
        }

        // 阶段2：回退 SSE 协议（旧版 MCP 协议）
        HttpClientSseClientTransport transport = HttpClientSseClientTransport.builder(url)
                .connectTimeout(Duration.ofMillis(timeout))
                .build();

        McpSyncClient client = buildSyncClient(transport, timeout);
        client.initialize();
        log.info("MCP remote server {} connected via SSE (url: {})", name, url);
        return client;
    }

    /**
        * 构建 McpSyncClient — 统一处理 SSE 和 StreamableHTTP 两种 transport
        * MCP SDK 0.16.0 的 McpClient.sync() 分别接受 SSE 和 StreamableHTTP transport
        * 不共享统一 Transport 接口，因此需要 instanceof 分支
        * 但公共的 capabilities/clientInfo/requestTimeout 配置已提取为常量，避免重复
     */
    private McpSyncClient buildSyncClient(Object transport, int timeout) {
        McpClient.SyncSpec spec;
        if (transport instanceof HttpClientSseClientTransport sse) {
            spec = McpClient.sync(sse);
        } else if (transport instanceof HttpClientStreamableHttpTransport http) {
            spec = McpClient.sync(http);
        } else {
            throw new IllegalArgumentException("Unsupported transport type: " + transport.getClass().getName());
        }
        return spec
                .requestTimeout(Duration.ofMillis(timeout))
                .capabilities(CAPABILITIES)
                .clientInfo(new McpSchema.Implementation(CLIENT_NAME, CLIENT_VERSION))
                .build();
    }
}