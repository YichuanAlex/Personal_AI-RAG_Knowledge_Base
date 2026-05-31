package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.core.memory.search.HybridSearchOptions;

import java.util.List;

/**
 * 记忆存储接口 — 与 TS memory/MemoryStore.ts 1:1 对应 + Hybrid Search 扩展。
 * 定义记忆持久化的标准接口：
 * - get(directory, userId, path) -> MemoryEntry
 * - write(directory, userId, path, content) -> MemoryEntry
 * - write(directory, userId, path, content, type, description, confidence) -> MemoryEntry
 * - append(directory, userId, path, content) -> MemoryEntry
 * - append(directory, userId, path, content, type, description) -> MemoryEntry
 * - remove(directory, userId, path) -> void
 * - search(query, directory, userId, maxResults, minScore) -> MemoryEntry[]
 * - hybridSearch(query, queryVector, directory, userId, maxResults, minScore, opts) -> MemoryEntry[]
 * - listPaths(directory, userId) -> string[]
 */
public interface MemoryStore {

    /** 获取记忆条目（默认 global scope） */
    default Memory get(String directory, String userId, String path) {
        return get(directory, userId, com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope.storageGlobal(), path);
    }

    Memory get(String directory, String userId, String workspaceScope, String path);

    /** 写入/覆盖记忆条目（不含分类字段） */
    Memory write(String directory, String userId, String path, String content);

    /** 写入/覆盖记忆条目（含分类字段+置信度） — 首次持久化时包含 type/description/confidence */
    default Memory write(String directory, String userId, String path, String content,
                         MemoryType type, String description, double confidence) {
        Memory m = write(directory, userId, path, content);
        if (m != null) {
            m.setType(type != null ? type : MemoryType.inferFromPath(path));
            if (description != null && !description.isBlank()) m.setDescription(description);
            m.setConfidence(confidence);
        }
        return m;
    }

    /** 写入/覆盖记忆条目（含分类字段+置信度+来源） — 首次持久化时包含 type/description/confidence/source */
    default Memory write(String directory, String userId, String path, String content,
                         MemoryType type, String description, double confidence, MemorySource source) {
        Memory m = write(directory, userId, path, content, type, description, confidence);
        if (m != null && source != null) {
            m.setSource(source.name());
        }
        return m;
    }

    /** 追加内容到记忆条目（不含分类字段） */
    Memory append(String directory, String userId, String path, String content);

    /** 追加内容到记忆条目（含分类字段） — 追加时更新 type/description */
    default Memory append(String directory, String userId, String path, String content,
                          MemoryType type, String description) {
        Memory m = append(directory, userId, path, content);
        if (m != null) {
            m.setType(type != null ? type : MemoryType.inferFromPath(path));
            if (description != null && !description.isBlank()) m.setDescription(description);
        }
        return m;
    }

    /** 追加内容到记忆条目（含分类字段+来源） — 追加时更新 type/description/source */
    default Memory append(String directory, String userId, String path, String content,
                          MemoryType type, String description, MemorySource source) {
        Memory m = append(directory, userId, path, content, type, description);
        if (m != null && source != null) {
            m.setSource(source.name());
        }
        return m;
    }

    /** 删除记忆条目（默认 global scope） */
    default void remove(String directory, String userId, String path) {
        remove(directory, userId, com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope.storageGlobal(), path);
    }

    void remove(String directory, String userId, String workspaceScope, String path);

    /** 搜索记忆条目（降级关键词搜索） */
    List<Memory> search(String query, String directory, String userId, int maxResults, double minScore);

    /** Hybrid Search — 向量+BM25+Reranker混合搜索 */
    default List<Memory> hybridSearch(String query, float[] queryVector, String directory, String userId, int maxResults, double minScore, HybridSearchOptions opts) {
        // 默认降级为关键词搜索
        return search(query, directory, userId, maxResults, minScore);
    }

    /** 列出所有路径 */
    List<String> listPaths(String directory, String userId);
}