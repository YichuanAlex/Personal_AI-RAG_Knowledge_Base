package com.winning.ihs.agentrt.core.memory.search;

import com.winning.ihs.agentrt.base.mapper.MemoryMapper;
import com.winning.ihs.agentrt.base.model.Memory;

import java.util.List;

/**
 * pg_trgm BM25 全文搜索策略 — 委托 MemoryMapper.searchByTrgm。
 * 无 Mapper 时优雅降级返回空列表。
 */
public class Bm25Strategy implements HybridSearchStrategy {

    private final MemoryMapper memoryMapper;

    public Bm25Strategy(MemoryMapper memoryMapper) {
        this.memoryMapper = memoryMapper;
    }

    @Override
    public List<Memory> search(String query, float[] queryVector, String directory, String userId,
                               int maxResults, double minScore) {
        if (memoryMapper == null) return List.of();
        return memoryMapper.searchByTrgm(directory, userId, query, maxResults);
    }

    /**
     * BM25 搜索（不需要 queryVector） — 供 Pipeline 直接调用。
     */
    public List<Memory> search(String query, String directory, String userId, int maxResults) {
        if (memoryMapper == null) return List.of();
        if (directory != null) {
            return memoryMapper.searchByTrgm(directory, userId, query, maxResults);
        }
        return memoryMapper.searchByTrgmNoDir(userId, query, maxResults);
    }
}