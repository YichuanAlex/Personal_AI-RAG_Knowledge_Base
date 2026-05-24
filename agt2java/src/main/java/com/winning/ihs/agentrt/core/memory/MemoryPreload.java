package com.winning.ihs.agentrt.core.memory;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.base.service.MemoryService;

import java.util.Map;

/**
 * 记忆预置逻辑 — 与 TS memory/MemoryPreload.ts 1:1 对应。
 * 在每个提示周期前加载相关记忆上下文：
 * - 搜索记忆中的相关历史交互
 * - 格式化结果为 <memory_preload> 块
 * - 遵守令牌预算限制（maxTokens、maxEntries）
 * 使用静态 INSTANCE 单例模式，委托 MemoryService.loadPreload() 执行。
 */
public class MemoryPreload {

    private static final Logger log = LoggerFactory.getLogger(MemoryPreload.class);

    private static volatile MemoryPreload INSTANCE = null;

    private final MemoryService memoryService; // 记忆服务 — 执行底层搜索和预置
    private final AgentRTProp properties;    // 应用配置属性

    private MemoryPreload(MemoryService memoryService, AgentRTProp properties) {
        this.memoryService = memoryService;
        this.properties = properties;
    }

    /**
     * 初始化单例 — 在应用启动时调用一次。
     */
    public static void init(MemoryService memoryService, AgentRTProp properties) {
        if (INSTANCE != null) return;
        INSTANCE = new MemoryPreload(memoryService, properties);
        log.info("MemoryPreload initialized");
    }

    /**
     * 获取单例实例 — 未初始化时抛出 IllegalStateException。
     */
    public static MemoryPreload getInstance() {
        if (INSTANCE == null) {
            throw new IllegalStateException("MemoryPreload not initialized. Call init() first.");
        }
        return INSTANCE;
    }

    /** 加载会话的预置上下文 — 对应 TS MemoryPreload.load() */
    public String loadPreload(String sessionId, String userQuery, String userId) {
        return memoryService.loadPreload(sessionId, userQuery, userId);
    }

    /** 检查预置功能是否启用 — 需同时满足记忆功能启用和预置功能启用 */
    public boolean isEnabled() {
        return properties.getMemory().isEnabled() && properties.getMemory().getPreload().isEnabled();
    }

    /** 获取最大条目数配置 — 对应 TS MemoryPreload */
    public int getMaxEntries() {
        return properties.getMemory().getPreload().getMaxEntries();
    }

    /** 获取最大令牌数配置 — 对应 TS MemoryPreload */
    public int getMaxTokens() {
        return properties.getMemory().getPreload().getMaxTokens();
    }

}