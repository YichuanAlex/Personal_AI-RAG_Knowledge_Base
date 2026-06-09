package com.winning.ihs.agentrt.base.server;

import com.winning.ihs.agentrt.autoconfigure.AgentRTProperties;
import com.winning.ihs.agentrt.base.service.WebPtyWebSocketHandler;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
    * WebSocket 配置类 — 注册 Web 终端（WebPty）的 WebSocket Handler
    * 路径随 {@code agentrt.web.base-path} 配置（S1 默认 /agentrt/webpty/ws）
 */
@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final String wsPath;

    public WebSocketConfig(AgentRTProperties properties) {
        String base = properties.normalizedBasePath();
        wsPath = (base.isEmpty() ? "" : base) + "/webpty/ws";
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(WebPtyWebSocketHandler.INSTANCE, wsPath)
                .setAllowedOrigins("*");
    }
}
