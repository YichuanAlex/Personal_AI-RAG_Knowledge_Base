package com.winning.ihs.agentrt.core.memory.search;

import com.winning.ihs.agentrt.base.mapper.MemoryMapper;
import com.winning.ihs.agentrt.base.model.Memory;

import java.util.List;

/**
 * pgvector 向量相似度搜索策略 — 委托 MemoryMapper.searchByVector。
 * 无 Mapper 时优雅降级返回空列表。
 */
public class PgVectorStrategy implements HybridSearchStrategy {

    private final MemoryMapper memoryMapper;

    public PgVectorStrategy(MemoryMapper memoryMapper) {
        this.memoryMapper = memoryMapper;
    }

    @Override
    public List<Memory> search(String query, float[] queryVector, String directory, String userId,
                               int maxResults, double minScore) {
        if (memoryMapper == null) return List.of();
        if (queryVector == null || queryVector.length == 0) return List.of();

        String vectorStr = vectorToString(queryVector);
        if (directory != null) {
            return memoryMapper.searchByVector(directory, userId, vectorStr, maxResults);
        }
        return memoryMapper.searchByVectorNoDir(userId, vectorStr, maxResults);
    }

    static String vectorToString(float[] vec) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < vec.length; i++) {
            if (i > 0) sb.append(",");
            sb.append(vec[i]);
        }
        sb.append("]");
        return sb.toString();
    }
}