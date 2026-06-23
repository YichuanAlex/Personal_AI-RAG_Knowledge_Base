package com.winning.ihs.agentrt.base.utils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Process-wide event emitter — mirrors TS GlobalBus.ts 1:1.
 *
 * Static methods: emit(event, payload), on(event, listener), off(event, listener)
 * Instance methods (Spring @Component): createEmitter, broadcast, sendTo
 *
 * TS GlobalBus wraps Node.js EventEmitter with typed events.
 * Java GlobalBus splits into:
 * 1. Static in-process event dispatch (mirrors TS EventEmitter exactly)
 * 2. Spring-managed SSE emitter management (replaces SseEventBus)
 *
 * Bus.publish calls GlobalBus.emit (static) to forward events to SSE listeners,
 * mirroring how TS Bus.publish calls GlobalBus.emit.
 */
@Component
public class GlobalBus {

    /** Spring 构造后设置静态实例 */
    public GlobalBus() { INSTANCE = this; }
    /** 全局静态实例 */
    public static volatile GlobalBus INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(GlobalBus.class);

    // ===== 静态进程内事件监听器（对齐 TS EventEmitter） =====

    private static final Map<String, List<Consumer<Bus.GlobalBusEventPayload>>> staticListeners = new ConcurrentHashMap<>();

    // ===== 静态 SSE emitter 管理（全局，非实例级） =====

    private static final Map<String, SseEmitter> staticEmitters = new ConcurrentHashMap<>();

    // ===== SSE 心跳 — 对齐 TS streamSSE heartbeat，防止代理/浏览器超时断开 =====

    private static final ScheduledExecutorService heartbeatScheduler =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "sse-heartbeat");
                t.setDaemon(true);
                return t;
            });

    static {
        // 每 5 秒向所有活跃 emitter 发送 server.heartbeat 事件
        // 对齐 TS streamSSE heartbeat — 防止 Vite 反向代理/浏览器超时断开 SSE 连接
        heartbeatScheduler.scheduleAtFixedRate(() -> {
            if (staticEmitters.isEmpty()) return;
            Map<String, Object> heartbeat = Map.of("type", "server.heartbeat", "properties", Map.of());
            staticEmitters.forEach((clientId, emitter) -> {
                try {
                    emitter.send(SseEmitter.event().data(heartbeat));
                } catch (Exception e) {
                    if (ClientDisconnects.isDisconnect(e)) {
                        log.debug("Heartbeat: client disconnected {}, removing emitter", clientId);
                    } else {
                        log.warn("Heartbeat send failed, removing emitter {}: {}", clientId, e.getMessage());
                    }
                    staticEmitters.remove(clientId);
                }
            });
        }, 5, 5, TimeUnit.SECONDS);
    }

    // ===== 实例字段（未使用 — SSE 状态移至静态以配合 Bus 集成） =====

    private final Map<String, SseEmitter> emitters = staticEmitters;

    // ===== emit（对齐 TS GlobalBus.emit） — 静态 =====

    /**
     * 发射事件到进程内监听器 + SSE emitter。
     * 对齐 TS GlobalBus.emit(event, payload)。
     * 静态方法，Bus.publish 可直接调用无需 Spring bean 引用。
     */
    public static boolean emit(String event, Bus.GlobalBusEventPayload payload) {
        // 通知进程内监听器（对齐 TS EventEmitter.emit）
        notifyStaticListeners(event, payload);

        // 转发到 SSE emitter（替代 SseEventBus.broadcast）
        // 对齐 SSE 协议契约：Bus.publish 的事件必须包装为 {type, properties} 格式
        // 与 SseEventEmitter.emitPartUpdated() 等已包装的事件统一格式
        Bus.EventPayload innerPayload = payload.getPayload();
        if (innerPayload != null) {
            java.util.Map<String, Object> sseData = new java.util.LinkedHashMap<>();
            sseData.put("type", innerPayload.getType());
            sseData.put("properties", innerPayload.getProperties());
            broadcastSse(innerPayload.getType(), sseData);
        }

        // TS EventEmitter.emit 返回 true 表示存在监听器
        return true;
    }

    // ===== on（对齐 TS GlobalBus.on） — 静态 =====

    /**
     * 注册进程内监听器 — 对齐 TS GlobalBus.on(event, listener)。
     */
    public static void on(String event, Consumer<Bus.GlobalBusEventPayload> listener) {
        staticListeners.computeIfAbsent(event, k -> new CopyOnWriteArrayList<>())
                .add(listener);
    }

    // ===== off（对齐 TS GlobalBus.off） — 静态 =====

    /**
     * 移除进程内监听器 — 对齐 TS GlobalBus.off(event, listener)。
     */
    public static void off(String event, Consumer<Bus.GlobalBusEventPayload> listener) {
        List<Consumer<Bus.GlobalBusEventPayload>> list = staticListeners.get(event);
        if (list != null) {
            list.remove(listener);
        }
    }

    // ===== SSE emitter 管理（实例方法，供 Spring @Component 注入使用） =====

    /**
     * 为客户端创建 SSE emitter — 对齐 SseEventBus.createEmitter。
     */

    public SseEmitter createEmitter(String clientId) {
        SseEmitter emitter = new SseEmitter(30 * 60 * 1000L); // 30min timeout
        emitter.onCompletion(() -> {
            log.info("SSE emitter completed: {}", clientId);
            staticEmitters.remove(clientId);
        });
        emitter.onTimeout(() -> {
            log.info("SSE emitter timed out: {}", clientId);
            staticEmitters.remove(clientId);
        });
        emitter.onError(e -> {
            if (ClientDisconnects.isDisconnect(e)) {
                log.debug("SSE client disconnected: {}", clientId);
            } else {
                log.warn("SSE emitter error: {} - {}", clientId, e.getMessage());
            }
            staticEmitters.remove(clientId);
        });
        staticEmitters.put(clientId, emitter);
        return emitter;
    }

    /**
     * 广播事件到所有 SSE emitter + 进程内静态监听器。
     *
     * <p>之前 broadcast 仅推送 SSE，不通知进程内监听器，
     * 导致 {@code GlobalBus.on(event, listener)} 注册的 ChatStateCallback 等监听器收不到事件。
     * 现统一走 SSE + 进程内双通道，与 {@link #emit} 行为一致，
     * 避免调用者遗漏 {@code emit} 调用。</p>
     *
     * <p>data 格式自适应：
     * <ul>
     *   <li>{@code {type, properties}} 信封格式 → 提取 inner properties 作为监听器载荷</li>
     *   <li>扁平 Map → 整个 data 作为监听器载荷</li>
     * </ul></p>
     */
    public void broadcast(String eventType, Object data) {
        broadcastSse(eventType, data);

        // 进程内监听器通知 — 从 data 中提取 properties
        Map<String, Object> properties;
        if (data instanceof Map<?, ?> map) {
            Object innerProps = map.get("properties");
            if (innerProps instanceof Map<?, ?> inner) {
                @SuppressWarnings("unchecked")
                Map<String, Object> casted = (Map<String, Object>) inner;
                properties = casted;
            } else {
                @SuppressWarnings("unchecked")
                Map<String, Object> casted = (Map<String, Object>) map;
                properties = casted;
            }
        } else {
            properties = Map.of("_raw", data);
        }
        notifyStaticListeners(eventType, new Bus.GlobalBusEventPayload(null,
                new Bus.EventPayload(eventType, properties)));
    }

    /**
     * 向指定 SSE 客户端发送事件 — 对齐 SseEventBus.sendTo。
     */
    public void sendTo(String clientId, String eventType, Object data) {
        SseEmitter emitter = staticEmitters.get(clientId);
        if (emitter != null) {
            try {
                // 同 broadcastSse：不设 event name，确保浏览器 onmessage 可接收
                emitter.send(SseEmitter.event().data(data));
            } catch (Exception e) {
                if (!ClientDisconnects.isDisconnect(e)) {
                    log.warn("Failed to send SSE event to {}: {}", clientId, e.getMessage());
                }
                staticEmitters.remove(clientId);
            }
        }
    }

    // ===== 私有辅助方法 =====

    private static void notifyStaticListeners(String event, Bus.GlobalBusEventPayload payload) {
        List<Consumer<Bus.GlobalBusEventPayload>> list = staticListeners.get(event);
        if (list == null) return;
        for (Consumer<Bus.GlobalBusEventPayload> listener : list) {
            try {
                listener.accept(payload);
            } catch (Exception e) {
                log.warn("GlobalBus listener error: {}", e.getMessage());
            }
        }
    }

    private static void broadcastSse(String eventType, Object data) {
        staticEmitters.forEach((clientId, emitter) -> {
            try {
                // 不设置 SSE event name — 浏览器 EventSource.onmessage 只处理无名称/默认 "message" 类型事件；
                // 自定义 event name（如 event:message.updated）不会触发 onmessage，需要 addEventListener 才能接收。
                // 前端已从 data 的 type 字段获取事件类型，无需 SSE event name。
                emitter.send(SseEmitter.event().data(data));
            } catch (Exception e) {
                if (!ClientDisconnects.isDisconnect(e)) {
                    log.warn("Failed to send SSE event to {}: {}", clientId, e.getMessage());
                }
                staticEmitters.remove(clientId);
            }
        });
    }

    /** 获取所有 emitter 映射表 */
    public Map<String, SseEmitter> getEmitters() { return emitters; }
}