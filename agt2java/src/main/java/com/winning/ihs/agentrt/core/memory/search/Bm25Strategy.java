package com.winning.ihs.agentrt.core.memory.search;

import com.winning.ihs.agentrt.base.mapper.MemoryMapper;
import com.winning.ihs.agentrt.base.model.Memory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * BM25 全文搜索策略 — 委托 MemoryMapper.searchByTrgm。
 * pg_trgm 不可用时自动降级为 ILIKE 关键词搜索。
 */
public class Bm25Strategy implements HybridSearchStrategy {

    private static final Logger log = LoggerFactory.getLogger(Bm25Strategy.class);
    private final MemoryMapper memoryMapper;
    private volatile boolean pgTrgmAvailable = true; // 默认可用，首次失败后降级

    public Bm25Strategy(MemoryMapper memoryMapper) {
        this.memoryMapper = memoryMapper;
        // 启动时尝试创建 pg_trgm 扩展
        tryCreateExtension();
    }

    private void tryCreateExtension() {
        if (memoryMapper == null) return;
        try {
            memoryMapper.createPgTrgmExtension();
            pgTrgmAvailable = true;
            log.info("pg_trgm extension created/verified successfully");
        } catch (Exception e) {
            pgTrgmAvailable = false;
            log.warn("pg_trgm extension not available, BM25 will fall back to ILIKE: {}", e.getMessage());
        }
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

        if (pgTrgmAvailable) {
            try {
                List<Memory> results;
                if (directory != null) {
                    results = memoryMapper.searchByTrgm(directory, userId, query, maxResults);
                } else {
                    String scope = PgVectorStrategy.scopedRead(opts);
                    results = memoryMapper.searchByTrgmScoped(userId, scope, query, maxResults);
                }
                return results;
            } catch (Exception e) {
                // pg_trgm 函数调用失败 — 降级到 ILIKE
                pgTrgmAvailable = false;
                log.warn("pg_trgm search failed, falling back to ILIKE: {}", e.getMessage());
            }
        }

        // 降级: ILIKE 关键词搜索
        String pattern = "%" + query + "%";
        if (directory != null) {
            return memoryMapper.searchByIlike(directory, userId, pattern, maxResults);
        }
        String scope = PgVectorStrategy.scopedRead(opts);
        return memoryMapper.searchByIlikeScoped(userId, scope, pattern, maxResults);
    }
}