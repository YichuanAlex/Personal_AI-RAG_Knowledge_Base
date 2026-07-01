package com.winning.ihs.agentrt.rag.spi;

import java.util.List;

/**
 * 重排 Provider —— 默认 no-op（透传），可挂 bge-reranker cross-encoder。
 */
public interface RagReranker {

    /**
     * 对候选列表重排序。
     * @param query       原始查询文本
     * @param candidates  候选记录列表
     * @param topN        返回条数
     * @return 重排后结果（按相关性降序）
     */
    List<ScoredRecord> rerank(String query, List<ScoredRecord> candidates, int topN);
}
