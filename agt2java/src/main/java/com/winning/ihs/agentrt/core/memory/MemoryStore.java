package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.model.Memory;

import java.util.List;

/**
 * 记忆存储接口 — 与 TS memory/MemoryStore.ts 1:1 对应。
 * 定义记忆持久化的标准接口：
 * - get(directory, userId, path) -> MemoryEntry
 * - append(directory, userId, path, content) -> MemoryEntry
 * - write(directory, userId, path, content) -> MemoryEntry
 * - remove(directory, userId, path) -> void
 * - search(query, directory, userId, maxResults, minScore) -> MemoryEntry[]
 * - listPaths(directory, userId) -> string[]
 * Java 版实现使用 MyBatis + pgvector。
 */
public interface MemoryStore {

    /** 获取记忆条目 — 对应 TS MemoryStore.get() */
    Memory get(String directory, String userId, String path);

    /** 写入/覆盖记忆条目 — 对应 TS MemoryStore.write() */
    Memory write(String directory, String userId, String path, String content);

    /** 追加内容到记忆条目 — 对应 TS MemoryStore.append() */
    Memory append(String directory, String userId, String path, String content);

    /** 删除记忆条目 — 对应 TS MemoryStore.remove() */
    void remove(String directory, String userId, String path);

    /** 搜索记忆条目 — 对应 TS MemoryStore.search() */
    List<Memory> search(String query, String directory, String userId, int maxResults, double minScore);

    /** 列出所有路径 — 对应 TS MemoryStore.listPaths() */
    List<String> listPaths(String directory, String userId);
}