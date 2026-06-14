package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.mapper.MemoryMapper;
import com.winning.ihs.agentrt.base.model.Memory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * BM25 全文搜索策略 — 委托 MemoryMapper.searchByTextScoped。
 * pg_trgm 不可用时自动降级为 ILIKE 关键词搜索（已在 mapper SQL 中用 ILIKE）。
 */
public class Bm25Strategy implements HybridSearchStrategy {

    private static final Logger log = LoggerFactory.getLogger(Bm25Strategy.class);
    private final MemoryMapper memoryMapper;

    public Bm25Strategy(MemoryMapper memoryMapper) {
        this.memoryMapper = memoryMapper;
    }

    @Override
    public List<Memory> search(String query, float[] queryVector, String directory, String userId,
                               int maxResults, double minScore) {
        if (memoryMapper == null) return List.of();
        return doSearch(query, directory, userId, maxResults, null);
    }

    /**
     * BM25 搜索（不需要 queryVector） — 供 Pipeline 直接调用。
     */
    public List<Memory> search(String query, String directory, String userId, int maxResults) {
        return doSearch(query, directory, userId, maxResults, null);
    }

    public List<Memory> search(String query, String directory, String userId, int maxResults,
                               HybridSearchOptions opts) {
        if (memoryMapper == null) return List.of();
        return doSearch(query, directory, userId, maxResults, opts);
    }

    private List<Memory> doSearch(String query, String directory, String userId, int maxResults,
                                  HybridSearchOptions opts) {
        if (memoryMapper == null) return List.of();

        try {
            // 统一使用 searchByTextScoped（内部已用 ILIKE）
            String scope = (directory != null) ? directory : PgVectorStrategy.scopedRead(opts);
            return memoryMapper.searchByTextScoped(userId, scope, query, maxResults);
        } catch (Exception e) {
            log.warn("Text search failed: {}", e.getMessage());
            return List.of();
        }
    }
}
