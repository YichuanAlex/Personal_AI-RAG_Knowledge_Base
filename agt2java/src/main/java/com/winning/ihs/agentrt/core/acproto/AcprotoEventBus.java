package com.winning.ihs.agentrt.core.acproto;

import com.winning.ihs.agentrt.core.acproto.AcprotoSchemas.AcprotoEvent;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * ACP 事件总线 — 与 TS agent/acproto/AcprotoEventBus.ts 1:1 对齐。
 * 采用发布-订阅模式，支持多个事件处理器监听 ACP 事件。
 */
public class AcprotoEventBus {

    /** 构造时将实例注册为全局单例 */
    public AcprotoEventBus() { INSTANCE = this; }
    /** 全局单例引用，供其他组件直接获取事件总线 */
    public static volatile AcprotoEventBus INSTANCE;

    // 事件处理器列表，使用 CopyOnWriteArrayList 保证并发安全
    private final List<java.util.function.Consumer<AcprotoEvent>> handlers = new CopyOnWriteArrayList<>();

    /** 发布事件，通知所有已注册的处理器 */
    public void publish(AcprotoEvent event) {
        handlers.forEach(h -> h.accept(event));
    }

    /** 订阅事件，注册新的处理器 */
    public void subscribe(java.util.function.Consumer<AcprotoEvent> handler) {
        handlers.add(handler);
    }

}