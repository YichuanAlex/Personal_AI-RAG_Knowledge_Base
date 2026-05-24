package com.winning.ihs.agentrt.base.service;
import com.winning.ihs.agentrt.base.mapper.MapperHolder;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.base.model.Memory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.Map;

import org.springframework.stereotype.Service;

/**
 * 记忆存储与检索服务 — 提供记忆的读写、追加、搜索与预加载。
 */
@Service
public class MemoryService {

    /** Spring 构造后设置静态实例 */
    public MemoryService() { INSTANCE = this; }
    /** 全局静态实例，供非 Spring 管理类（如 MemoryTool）访问 */
    public static volatile MemoryService INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(MemoryService.class);

    /** 静态实例引用，供非 Spring 管理类访问 */



    /** 按路径获取记忆 */
    public Memory get(String directory, String userId, String path) {
        return MapperHolder.INSTANCE.memoryMapper.getByPath(directory, userId, path);
    }

    /** 写入或更新记忆 */
    public Memory write(String directory, String userId, String path, String content) {
        long now = System.currentTimeMillis();
        String hash = String.valueOf(content.hashCode());
        Memory existing = MapperHolder.INSTANCE.memoryMapper.getByPath(directory, userId, path);
        if (existing != null) {
            existing.setContent(content);
            existing.setContentHash(hash);
            existing.setUpdatedAt(now);
            MapperHolder.INSTANCE.memoryMapper.updateContent(existing);
            return existing;
        }
        Memory memory = new Memory();
        memory.setId(UUID.randomUUID().toString());
        memory.setDirectory(directory);
        memory.setUserId(userId);
        memory.setPath(path);
        memory.setContent(content);
        memory.setContentHash(hash);
        memory.setCreatedAt(now);
        memory.setUpdatedAt(now);
        MapperHolder.INSTANCE.memoryMapper.insertOrUpdate(memory);
        return memory;
    }

    /** 追加内容到已有记忆（若无则新建） */
    public Memory append(String directory, String userId, String path, String content) {
        Memory existing = MapperHolder.INSTANCE.memoryMapper.getByPath(directory, userId, path);
        if (existing != null) {
            String newContent = existing.getContent() + "\n" + content;
            return write(directory, userId, path, newContent);
        }
        return write(directory, userId, path, content);
    }

    /** 删除指定路径的记忆 */
    public void remove(String directory, String userId, String path) {
        MapperHolder.INSTANCE.memoryMapper.deleteByPath(directory, userId, path);
        log.info("Memory removed: {}/{}/{}", directory, userId, path);
    }

    /** 列出指定目录和用户下的所有记忆路径 */
    public List<String> listPaths(String directory, String userId) {
        return MapperHolder.INSTANCE.memoryMapper.listPaths(directory, userId);
    }

    /** 搜索记忆（按内容关键词匹配）。 */
    public List<Memory> search(String query, String directory, String userId, int maxResults, double minScore) {
        log.info("Memory search: query={}, dir={}, userId={}, max={}, minScore={}", query, directory, userId, maxResults, minScore);
        String effectiveDir = directory != null ? directory : "memory";
        String effectiveUser = userId != null ? userId : "usr_default";
        List<Memory> allMemories = MapperHolder.INSTANCE.memoryMapper.listByDirectory(effectiveDir, effectiveUser);
        List<Memory> results = new ArrayList<>();
        for (Memory m : allMemories) {
            Memory full = MapperHolder.INSTANCE.memoryMapper.getByPath(m.getDirectory(), m.getUserId(), m.getPath());
            if (full != null && full.getContent() != null &&
                full.getContent().toLowerCase().contains(query.toLowerCase())) {
                results.add(full);
                if (results.size() >= maxResults) break;
            }
        }
        log.info("Keyword search returned {} results", results.size());
        return results;
    }

    /**
     * 加载记忆预加载 — 为 session 注入相关的历史上下文。
     * 由 PromptService 在步骤 1 中调用。
     */
    public String loadPreload(String sessionId, String userQuery, String userId) {
        if (!AgentRTProp.INSTANCE.getMemory().isEnabled() || !AgentRTProp.INSTANCE.getMemory().getPreload().isEnabled()) {
            return "";
        }

        try {
            int maxEntries = AgentRTProp.INSTANCE.getMemory().getPreload().getMaxEntries();
            int maxTokens = AgentRTProp.INSTANCE.getMemory().getPreload().getMaxTokens();

            List<Memory> relevant = search(userQuery, null, userId, maxEntries, 0.5);
            if (relevant.isEmpty()) return "";

            StringBuilder sb = new StringBuilder();
            sb.append("<memory_preload>\n");
            sb.append("Relevant context from previous interactions:\n\n");

            int estimatedTokens = 0;
            for (Memory m : relevant) {
                String entry = "- [" + m.getPath() + "] " + m.getContent() + "\n";
                int entryTokens = entry.length() / 3;
                if (estimatedTokens + entryTokens > maxTokens) break;
                sb.append(entry);
                estimatedTokens += entryTokens;
            }

            sb.append("</memory_preload>");
            return sb.toString();
        } catch (Exception e) {
            log.warn("Memory preload failed: {}", e.getMessage());
            return "";
        }
    }

    /** 归档 session 概要到记忆 */
    public void archiveSession(String sessionId, String userId, String directory) {
        log.info("Memory archive session: sessionId={}, userId={}, directory={}", sessionId, userId, directory);
        String archivePath = "sessions/" + sessionId + "/summary";
        write(directory, userId, archivePath, "Session " + sessionId + " archived at " + System.currentTimeMillis());
    }
}