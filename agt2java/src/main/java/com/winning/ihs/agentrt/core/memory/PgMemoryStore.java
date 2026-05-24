package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.mapper.MemoryMapper;
import com.winning.ihs.agentrt.base.model.Memory;

import java.util.List;
import java.util.UUID;

/**
 * PostgreSQL 记忆存储实现。
 * 在 PostgreSQL 中存储记忆条目，检索采用关键词匹配。
 * 此类为 1:1 结构对齐版本，实际实现委托给 MemoryService。
 */
public class PgMemoryStore implements MemoryStore {

    private final MemoryMapper memoryMapper;       // MyBatis 记忆数据映射器

    public PgMemoryStore(MemoryMapper memoryMapper) {
        this.memoryMapper = memoryMapper;
    }

    @Override
    public Memory get(String directory, String userId, String path) {
        return memoryMapper.getByPath(directory, userId, path);
    }

    @Override
    public Memory write(String directory, String userId, String path, String content) {
        long now = System.currentTimeMillis(); // 当前时间戳
        String hash = String.valueOf(content.hashCode()); // 内容哈希值
        Memory existing = memoryMapper.getByPath(directory, userId, path);
        if (existing != null) { // 已存在条目 — 更新内容、哈希和时间戳
            existing.setContent(content);
            existing.setContentHash(hash);
            existing.setUpdatedAt(now);
            memoryMapper.updateContent(existing);
            return existing;
        }
        // 新条目 — 构建完整 Memory 对象并插入
        Memory memory = new Memory();
        memory.setId(UUID.randomUUID().toString());
        memory.setDirectory(directory);
        memory.setUserId(userId);
        memory.setPath(path);
        memory.setContent(content);
        memory.setContentHash(hash);
        memory.setCreatedAt(now);
        memory.setUpdatedAt(now);
        memoryMapper.insertOrUpdate(memory);
        return memory;
    }

    @Override
    public Memory append(String directory, String userId, String path, String content) {
        Memory existing = memoryMapper.getByPath(directory, userId, path);
        if (existing != null) { // 已存在条目 — 拼接新内容后调用 write 更新
            String newContent = existing.getContent() + "\n" + content;
            return write(directory, userId, path, newContent);
        }
        return write(directory, userId, path, content);
    }

    @Override
    public void remove(String directory, String userId, String path) {
        memoryMapper.deleteByPath(directory, userId, path);
    }

    @Override
    public List<Memory> search(String query, String directory, String userId, int maxResults, double minScore) {
        // 关键词搜索（简化实现：返回目录下列表，由上层再做内容过滤）
        return memoryMapper.listByDirectory(directory, userId);
    }

    @Override
    public List<String> listPaths(String directory, String userId) {
        return memoryMapper.listPaths(directory, userId);
    }

}