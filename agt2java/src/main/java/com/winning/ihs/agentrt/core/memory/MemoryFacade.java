package com.winning.ihs.agentrt.core.memory;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.memory.ContentScanner;
import com.winning.ihs.agentrt.core.memory.MemoryType;
import com.winning.ihs.agentrt.base.service.MemoryService;

import java.util.List;
import java.util.Map;

/**
 * 记忆门面 — 与 TS memory/Memory.ts 1:1 对应。
 * TS Memory 是所有记忆操作的中央门面。
 * Java 版命名为 MemoryFacade 以避免与 model.entity.Memory 冲突。
 * 使用静态 INSTANCE 单例模式（通过 init() 初始化），无 DI、无 Spring 注解。
 * 委托 MemoryService 执行实际操作。
 */
public class MemoryFacade {

    private static final Logger log = LoggerFactory.getLogger(MemoryFacade.class);

    private static volatile MemoryFacade INSTANCE = null;

    private final MemoryService memoryService; // 记忆服务 — 执行底层持久化操作
    private final AgentRTProp properties;    // 应用配置属性

    private MemoryFacade(MemoryService memoryService, AgentRTProp properties) {
        this.memoryService = memoryService;
        this.properties = properties;
    }

    /**
     * 初始化单例 — 在应用启动时调用一次。
     */
    public static void init(MemoryService memoryService, AgentRTProp properties) {
        if (INSTANCE != null) return;
        INSTANCE = new MemoryFacade(memoryService, properties);
        log.info("MemoryFacade initialized");
    }

    /**
     * 获取单例实例 — 未初始化时抛出 IllegalStateException。
     */
    public static MemoryFacade getInstance() {
        if (INSTANCE == null) {
            throw new IllegalStateException("MemoryFacade not initialized. Call init() first.");
        }
        return INSTANCE;
    }

    /** 获取记忆条目 — 对应 TS Memory.get() */
    public Memory get(String directory, String userId, String path) {
        return memoryService.get(directory, userId, path);
    }

    /** 写入/覆盖记忆条目 — 对应 TS Memory.write() */
    public Memory write(String directory, String userId, String path, String content) {
        return memoryService.write(directory, userId, path, content);
    }

    /** 写入记忆条目（带 type 和 description） — 首次持久化包含分类字段+置信度 */
    public Memory write(String directory, String userId, String path, String content, MemoryType type, String description) {
        return memoryService.write(directory, userId, path, content, type, description);
    }

    /** 追加内容到记忆条目 — 对应 TS Memory.append() */
    public Memory append(String directory, String userId, String path, String content) {
        return memoryService.append(directory, userId, path, content);
    }

    /** 追加记忆条目（带 type 和 description） — 首次持久化包含分类字段 */
    public Memory append(String directory, String userId, String path, String content, MemoryType type, String description) {
        return memoryService.append(directory, userId, path, content, type, description);
    }

    /** 删除记忆条目 — 对应 TS Memory.remove() */
    public void remove(String directory, String userId, String path) {
        memoryService.remove(directory, userId, path);
    }

    /** 搜索记忆条目 — 对应 TS Memory.search() */
    public List<Memory> search(String query, String directory, String userId, int maxResults) {
        return memoryService.search(query, directory, userId, maxResults, 0.5);
    }

    /** 列出所有路径 — 对应 TS Memory.listPaths() */
    public List<String> listPaths(String directory, String userId) {
        return memoryService.listPaths(directory, userId);
    }

    /** 加载预置上下文 — 对应 TS Memory.preload() */
    public String preload(String sessionId, String userQuery, String userId) {
        return memoryService.loadPreload(sessionId, userQuery, userId);
    }

    /** 归档会话记忆 — 对应 TS Memory.archiveSession() */
    public void archiveSession(String sessionId, String userId, String directory) {
        memoryService.archiveSession(sessionId, userId, directory);
    }

    /** 校验内容安全性 — 委托 ContentScanner */
    public ContentScanner.ScanResult validateContent(String content) {
        return ContentScanner.scan(content);
    }

    /** 后台提取 — 签名（Phase 6 实现） */
    public void extractFromSession(String sessionId, String userId) {
        log.info("extractFromSession called: sessionId={}, userId={} — Phase 6 implementation pending", sessionId, userId);
    }

    /** 整合器 — 聚类+精炼+降权（不直接删除，低价值降到0.15让冷存储归档接管） */
    public void consolidate(String directory, String userId) {
        memoryService.consolidate(directory, userId);
    }

    /** 搬运临时域至主域 — Phase 7-2 */
    public int migrateDirectory(String fromDirectory, String toDirectory, String userId) {
        return memoryService.migrateDirectory(fromDirectory, toDirectory, userId);
    }

    /** 团队共享搜索 — Phase 7-3 */
    public List<Memory> searchTeam(String query, String teamName, int maxResults) {
        return memoryService.searchTeam(query, teamName, maxResults, 0.5);
    }

}