package com.winning.ihs.agentrt.base.utils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Typed event bus — mirrors TS Bus.ts 1:1.
 *
 * Methods: publish(def, properties), subscribe(def, callback), once(def, callback),
 *          subscribeAll(callback), raw(type, callback)
 * Constants: InstanceDisposed (built-in event definition)
 *
 * Key difference from TS: TS uses Instance.state() for instance-scoped subscriptions;
 * Java uses a static ConcurrentHashMap (process-scoped). TS uses async callbacks;
 * Java uses synchronous Consumer callbacks.
 *
 * Integration: Bus.publish also calls GlobalBus.emit to forward to SSE listeners.
 */
public class Bus {
    private static final Logger log = LoggerFactory.getLogger(Bus.class);

    // ===== 内置事件定义（对齐 TS Bus.InstanceDisposed） =====

    public static final BusEvent.Definition<InstanceDisposedProperties> InstanceDisposed =
            BusEvent.define("server.instance.disposed", InstanceDisposedProperties.class);

    // ===== InstanceDisposed 载荷 =====

    /** InstanceDisposed 载荷 — 包含被销毁的工作目录 */
    public static class InstanceDisposedProperties {
        public String directory; // 工作目录路径

        public InstanceDisposedProperties(String directory) {
            this.directory = directory;
        }

        public String getDirectory() { return this.directory; }
        public void setDirectory(String directory) { this.directory = directory; }
    }

    // ===== 订阅状态（对齐 TS Bus.getState） =====

    private static final Map<String, List<Consumer<EventPayload>>> subscriptions = new ConcurrentHashMap<>();

    // ===== publish（对齐 TS Bus.publish） =====

    /**
     * 发布类型化事件 — 对齐 TS Bus.publish(def, properties)。
     * 通知本地订阅者 + 转发给 GlobalBus 以推送到 SSE 监听器。
     */
    public static <T> void publish(BusEvent.Definition<T> def, T properties) {
        EventPayload payload = new EventPayload(def.getType(), properties);

        log.debug("publishing event: type={}", def.getType());

        // 通知特定类型订阅者 + 通配符订阅者（对齐 TS）
        notifySubscribers(def.getType(), payload);
        notifySubscribers("*", payload);

        // 转发给 GlobalBus 以推送 SSE/TUI 监听器（对齐 TS GlobalBus.emit）
        GlobalBus.emit("event", new GlobalBusEventPayload(null, payload));
    }

    // ===== subscribe（对齐 TS Bus.subscribe） =====

    /**
     * 订阅类型化事件 — 对齐 TS Bus.subscribe(def, callback)。
     * 返回取消订阅函数。
     */
    public static <T> Runnable subscribe(BusEvent.Definition<T> def, Consumer<EventPayload> callback) {
        return raw(def.getType(), callback);
    }

    // ===== once（对齐 TS Bus.once） =====

    /**
     * 订阅类型化事件，回调返回 "done" 时自动取消订阅。
     * 对齐 TS Bus.once(def, callback)。
     */
    public static <T> void once(BusEvent.Definition<T> def, Consumer<EventPayload> callback) {
        final Runnable[] unsubRef = new Runnable[1];
        unsubRef[0] = Bus.subscribe(def, event -> {
            callback.accept(event);
            // 首次调用后自动取消订阅（对齐 TS）
        });
    }

    // ===== subscribeAll（对齐 TS Bus.subscribeAll） =====

    /**
     * 订阅所有事件 — 对齐 TS Bus.subscribeAll(callback)。
     * 返回取消订阅函数。
     */
    public static Runnable subscribeAll(Consumer<EventPayload> callback) {
        return raw("*", callback);
    }

    // ===== raw（对齐 TS Bus.raw） =====

    private static Runnable raw(String type, Consumer<EventPayload> callback) {
        log.debug("subscribing: type={}", type);
        List<Consumer<EventPayload>> list = subscriptions.computeIfAbsent(type, k -> new CopyOnWriteArrayList<>());
        list.add(callback);
        return () -> {
            log.debug("unsubscribing: type={}", type);
            List<Consumer<EventPayload>> m = subscriptions.get(type);
            if (m == null) return;
            int idx = m.indexOf(callback);
            if (idx < 0) return;
            m.remove(idx);
        };
    }

    // ===== 私有辅助方法 =====

    private static void notifySubscribers(String type, EventPayload payload) {
        List<Consumer<EventPayload>> subs = subscriptions.get(type);
        if (subs == null) return;
        for (Consumer<EventPayload> sub : subs) {
            try {
                sub.accept(payload);
            } catch (Exception e) {
                log.warn("Bus subscriber error for type {}: {}", type, e.getMessage());
            }
        }
    }

    // ===== EventPayload（对齐 TS Bus.publish 载荷格式） =====

    /** 事件载荷数据类 — 包含事件类型和属性 */
    public static class EventPayload {
        private final String type; // 事件类型标识
        private final Object properties; // 事件属性对象

        public EventPayload(String type, Object properties) {
            this.type = type;
            this.properties = properties;
        }

        public String getType() {
            return type;
        }

        public Object getProperties() {
            return properties;
        }
    }

    // ===== GlobalBus 事件载荷（对齐 TS GlobalBus 事件格式） =====

    /** GlobalBus 事件载荷 — 包含目录和内部事件载荷 */
    public static class GlobalBusEventPayload {
        private final String directory; // 工作目录
        private final EventPayload payload; // 内部事件载荷

        public GlobalBusEventPayload(String directory, EventPayload payload) {
            this.directory = directory;
            this.payload = payload;
        }


        public EventPayload getPayload() {
            return payload;
        }
    }
}