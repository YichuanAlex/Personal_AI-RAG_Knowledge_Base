package com.winning.ihs.agentrt.find.engine;

import com.winning.ihs.agentrt.find.engine.SearchResult;

import java.util.List;

/**
 * L6 重排器接口 — 对搜索结果进行二次排序。
 * <p>
 * 位于 L5 合并之后、L7 TopK 之前。
 */
public interface L6Reranker {

    /**
     * 对搜索结果重排序。
     *
     * @param results 初始搜索结果（不为 null）
     * @param query   查询文本
     * @return 重排后的结果列表
     */
    List<SearchResult> rerank(List<SearchResult> results, String query);
}