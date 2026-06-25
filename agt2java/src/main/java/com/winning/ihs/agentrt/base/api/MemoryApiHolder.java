package com.winning.ihs.agentrt.base.api;

/**
 * MemoryApi 全局静态持有者 — 由 {@link MemoryApiImpl} 在构造器中赋值。
 */
public class MemoryApiHolder {
    public static volatile MemoryApi INSTANCE;
}
