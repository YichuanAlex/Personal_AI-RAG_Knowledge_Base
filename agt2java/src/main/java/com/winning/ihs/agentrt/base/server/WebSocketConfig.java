package com.winning.ihs.agentrt.base.server;

import com.winning.ihs.agentrt.base.service.WebPtyWebSocketHandler;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
    * WebSocket 配置类 — 注册 Web 终端（WebPty）的 WebSocket Handler
    * 将 WebPtyWebSocketHandler 映射到 /agentrt/webpty/ws 路径
    * 前端通过该路径建立 WebSocket 连接实现终端交互
 */
@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    /**
        * 注册 WebSocket Handler 到指定路径，允许所有来源连接
     */
    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(WebPtyWebSocketHandler.INSTANCE, "/agentrt/webpty/ws")
                .setAllowedOrigins("*");
    }
}