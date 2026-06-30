package com.winning.ihs.agentrt.mcp.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.mcp.conn.BuiltinMcpIds;
import io.modelcontextprotocol.json.jackson2.JacksonMcpJsonMapper;
import io.modelcontextprotocol.server.McpStatelessSyncServer;
import io.modelcontextprotocol.server.transport.WebMvcStatelessServerTransport;
import io.modelcontextprotocol.spec.McpSchema;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.mcp.annotation.spring.SyncMcpAnnotationProviders;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.ServerResponse;

import java.util.ArrayList;
import java.util.List;

/**
 * 在 5700 端口注册四个内置 MCP Streamable HTTP（Stateless）端点：/mcp/tdx、/mcp/img、/mcp/tfs、/mcp/mail。
 */
@Configuration
public class BuiltinMcpSvrConfigure {

    private static final Logger log = LoggerFactory.getLogger(BuiltinMcpSvrConfigure.class);

    @Bean
    RouterFunction<ServerResponse> builtinMcpRouter(
            TdxMcpToolBeans tdxTools,
            ImgMcpToolBeans imgTools,
            TfsMcpToolBeans tfsTools,
            MailMcpToolBeans mailTools) {
        List<RouterFunction<ServerResponse>> routes = new ArrayList<>();
        routes.add(registerServer(BuiltinMcpIds.TDX, "tdx-finance", tdxTools.handlers()));
        routes.add(registerServer(BuiltinMcpIds.IMG, "img-recognize", imgTools.handlers()));
        routes.add(registerServer(BuiltinMcpIds.TFS, "tfs-mcp", tfsTools.handlers()));
        routes.add(registerServer(BuiltinMcpIds.MAIL, "mail-smtp-imap", mailTools.handlers()));
        RouterFunction<ServerResponse> combined = routes.get(0);
        for (int i = 1; i < routes.size(); i++) {
            combined = combined.and(routes.get(i));
        }
        return combined;
    }

    private RouterFunction<ServerResponse> registerServer(String id, String serverName, List<Object> handlers) {
        var jsonMapper = new JacksonMcpJsonMapper(new ObjectMapper());
        var tools = SyncMcpAnnotationProviders.statelessToolSpecifications(handlers);
        WebMvcStatelessServerTransport transport = WebMvcStatelessServerTransport.builder()
                .jsonMapper(jsonMapper)
                .messageEndpoint(BuiltinMcpIds.endpointPath(id))
                .build();

        McpStatelessSyncServer server = io.modelcontextprotocol.server.McpServer.sync(transport)
                .serverInfo(serverName, "1.0.0")
                .capabilities(McpSchema.ServerCapabilities.builder().tools(true).build())
                .tools(tools)
                .build();
        BuiltinMcpSvrRegistry.register(id, server, tools);
        log.info("Registered builtin MCP server {} at {}", serverName, BuiltinMcpIds.endpointPath(id));
        return transport.getRouterFunction();
    }
}
