package com.winning.ihs.agentrt.core.acproto;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;



import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * Event handler registry for ACP — mirrors TS agent/acproto/AcprotoEventHandlers.ts.
 * Registers and dispatches event handlers for different ACP event types.
 */
public class AcprotoEventHandlers {

    public AcprotoEventHandlers() { INSTANCE = this; } // 构造时设置全局单例
    public static volatile AcprotoEventHandlers INSTANCE; // 全局单例实例
    private static final Logger log = LoggerFactory.getLogger(AcprotoEventHandlers.class); // 日志记录器

    private final ConcurrentHashMap<String, BiConsumer<String, Map<String, Object>>> handlers = new ConcurrentHashMap<>(); // 事件类型→处理器映射

    /** 注册事件处理器
     * @param eventType 事件类型
     * @param handler 处理器，接受（会话ID, 数据Map） */
    public void register(String eventType, BiConsumer<String, Map<String, Object>> handler) {
        handlers.put(eventType, handler);
        log.info("Registered ACP event handler for type: {}", eventType);
    }

    /** 处理传入事件，分发到已注册的处理器
     * @param eventType 事件类型
     * @param sessionId 会话ID
     * @param data 事件数据映射 */
    public void handle(String eventType, String sessionId, Map<String, Object> data) {
        BiConsumer<String, Map<String, Object>> handler = handlers.get(eventType);
        if (handler != null) {
            handler.accept(sessionId, data);
        } else {
            log.warn("No handler registered for ACP event type: {}", eventType);
        }
    }

    /** 注销指定事件类型的处理器
     * @param eventType 要移除的事件类型 */
    public void unregister(String eventType) {
        handlers.remove(eventType);
        log.info("Unregistered ACP event handler for type: {}", eventType);
    }

    public ConcurrentHashMap<String, BiConsumer<String, Map<String, Object>>> getHandlers() { return handlers; }
}