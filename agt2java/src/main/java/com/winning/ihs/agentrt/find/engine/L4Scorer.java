package com.winning.ihs.agentrt.find.engine;

import com.winning.ihs.agentrt.find.engine.SearchDocument;

import java.util.List;

/**
 * 评分器接口 — 对单个文档计算与查询的相关性分数。
 */
public interface L4Scorer {

    /**
     * 计算文档与查询的相关性分数。
     *
     * @param document 待评分文档
     * @param query    查询文本（已原始输入，未分词）
     * @param tokens   查询分词结果
     * @return 相关性分数（>= 0，0 表示不匹配）
     */
    double score(SearchDocument document, String query, List<String> tokens);
}
