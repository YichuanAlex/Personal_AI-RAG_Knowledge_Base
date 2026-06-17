package com.winning.ihs.agentrt.base.server;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;


import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * SSE 事件总线 — 对齐 TS 的 Bus 事件广播机制。
 *
 * 管理 SSE emitter 注册/移除，提供事件广播和定向发送能力。
 */
@Component
public class SseEventBus {

    public SseEventBus() { INSTANCE = this; }
    /** 全局单例实例 */
    public static volatile SseEventBus INSTANCE;
    /** 服务端统一日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(SseEventBus.class);

    /** 已注册的 SSE emitter 映射表（clientId → SseEmitter） */
    private final Map<String, SseEmitter> emitters = new ConcurrentHashMap<>();


    /**
     * 创建新的 SSE emitter 并注册到总线，超时时间设为 30 分钟。
     * 设置合理超时避免 zombie emitter 在静默断连时永远残留；
     * 心跳机制会在发送失败时主动移除，超时是额外的兜底保护。
     */
    public SseEmitter createEmitter(String clientId) {
        SseEmitter emitter = new SseEmitter(30 * 60 * 1000L); // 30min timeout
        emitter.onCompletion(() -> {
            log.info("SSE emitter completed: {}", clientId);
            emitters.remove(clientId);
        });
        emitter.onTimeout(() -> {
            log.info("SSE emitter timed out: {}", clientId);
            emitters.remove(clientId);
        });
        emitter.onError(e -> {
            log.warn("SSE emitter error: {} - {}", clientId, e.getMessage());
            emitters.remove(clientId);
        });
        emitters.put(clientId, emitter);
        return emitter;
    }

    /**
     * 向所有已连接的客户端广播指定类型的事件。
     */
    public void broadcast(String eventType, Object data) {
        emitters.forEach((clientId, emitter) -> {
            try {
                emitter.send(SseEmitter.event().name(eventType).data(data));
            } catch (IOException e) {
                log.warn("Failed to send SSE event to {}: {}", clientId, e.getMessage());
                emitters.remove(clientId);
            }
        });
    }

    /**
     * 向指定客户端定向发送事件。
     */
    public void sendTo(String clientId, String eventType, Object data) {
        SseEmitter emitter = emitters.get(clientId);
        if (emitter != null) {
            try {
                emitter.send(SseEmitter.event().name(eventType).data(data));
            } catch (IOException e) {
                log.warn("Failed to send SSE event to {}: {}", clientId, e.getMessage());
                emitters.remove(clientId);
            }
        }
    }

    /** 获取已注册的 SSE emitter 映射表 */
    public Map<String, SseEmitter> getEmitters() { return emitters; }
}