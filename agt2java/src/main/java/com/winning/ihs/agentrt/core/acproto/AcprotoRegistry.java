package com.winning.ihs.agentrt.core.acproto;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ACP 客户端注册表 — 与 TS agent/acproto/AcprotoRegistry.ts 1:1 对齐。
 * 管理 ACP 客户端的注册、查询、列表和移除操作。
 */
public class AcprotoRegistry {

    /** 构造时将实例注册为全局单例 */
    public AcprotoRegistry() { INSTANCE = this; }
    /** 全局单例引用，供其他组件直接获取注册表 */
    public static volatile AcprotoRegistry INSTANCE;

    // ACP 客户端映射表，使用 ConcurrentHashMap 保证并发安全，key 为客户端 ID
    private final ConcurrentHashMap<String, AcprotoClient> clients = new ConcurrentHashMap<>();

    /** 注册 ACP 客户端到映射表 */
    public void register(AcprotoClient client) {
        clients.put(client.getId(), client);
    }

    /** 根据 ID 获取 ACP 客户端 */
    public AcprotoClient get(String id) {
        return clients.get(id);
    }

    /** 获取所有已注册的 ACP 客户端列表（不可变副本） */
    public List<AcprotoClient> list() {
        return List.copyOf(clients.values());
    }

    /** 根据 ID 移除 ACP 客户端 */
    public void remove(String id) {
        clients.remove(id);
    }

    /** 获取客户端映射表（供外部直接访问） */
    public ConcurrentHashMap<String, AcprotoClient> getClients() { return clients; }
}