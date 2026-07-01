package com.winning.ihs.agentrt.rag.spi;

import java.util.List;
import java.util.Map;

/**
 * 关键词/BM25 召回 Provider —— 与向量路并行，默认 PG 全文 + jieba 分词。
 */
public interface RagLexicalRetriever {

    /**
     * BM25/全文检索。
     * @param query    原始查询文本
     * @param tokens   分词后的 token 列表（jieba）
     * @param topK     返回条数
     * @param filters  结构化过滤
     * @param scope    workspace 隔离
     * @param collection 知识集合
     */
    List<ScoredRecord> search(String query, List<String> tokens, int topK,
                              Map<String, String> filters, String scope, String collection);
}
