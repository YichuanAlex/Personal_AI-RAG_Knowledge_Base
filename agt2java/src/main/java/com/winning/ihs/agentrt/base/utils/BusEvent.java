package com.winning.ihs.agentrt.base.utils;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * 类型化事件定义注册表 — 对齐 TS BusEvent.ts 1:1。
 *
 * 方法：define(type, propertiesClass)、payloads()
 * 静态注册表：Map<String, Definition>
 *
 * TS 使用 Zod schema 进行验证；Java 使用 Class<T> 提供类型安全。
 * TS 中的 "properties" 是 Zod schema；Java 中是载荷类型的 Java 类。
 */
public class BusEvent {

    // ===== 注册表（对齐 TS BusEvent.registry） =====

    private static final Map<String, Definition<?>> registry = new ConcurrentHashMap<>();

    // ===== define（对齐 TS BusEvent.define） =====

    /**
     * 定义类型化事件 — 对齐 TS BusEvent.define(type, properties)。
     * TS 中 properties 是 Zod schema；Java 中 propertiesClass 是载荷类型的 Java 类。
     * 注册定义到 BusEvent.registry 并返回。
     */
    public static <T> Definition<T> define(String type, Class<T> propertiesClass) {
        Definition<T> def = new Definition<>(type, propertiesClass);
        registry.put(type, def);
        return def;
    }

    // ===== payloads（对齐 TS BusEvent.payloads） =====

    /**
     * 获取所有已注册的事件定义 — 对齐 TS BusEvent.payloads()。
     * TS 返回 Zod 鉴别联合；Java 返回注册表 Map。
     */
    public static Map<String, Definition<?>> payloads() {
        return Map.copyOf(registry);
    }

    // ===== Definition 类（对齐 TS BusEvent.Definition 类型） =====

    /** 事件定义：包含事件类型字符串和载荷 Java 类 */
    public static class Definition<T> {
        private final String type; // 事件类型标识
        private final Class<T> propertiesClass; // 载荷 Java 类

        public Definition(String type, Class<T> propertiesClass) {
            this.type = type;
            this.propertiesClass = propertiesClass;
        }

        public String getType() {
            return type;
        }

        public Class<T> getPropertiesClass() {
            return propertiesClass;
        }
    }
}