package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.model.Memory;

import java.util.List;

/**
    * Hybrid Search 策略接口 — 各搜索分支的统一契约
    * 实现：PgVectorStrategy / Bm25Strategy / FileKeywordStrategy
 */
public interface HybridSearchStrategy {

    /**
        * 搜索记忆条目（PG 模式：带 queryVector / directory / userId）
     */
    List<Memory> search(String query, float[] queryVector, String directory, String userId,
                        int maxResults, double minScore);
}