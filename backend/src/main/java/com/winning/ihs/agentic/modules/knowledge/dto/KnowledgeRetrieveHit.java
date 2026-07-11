package com.winning.ihs.agentic.modules.knowledge.dto;

import lombok.Data;

@Data
public class KnowledgeRetrieveHit {
    private String id;
    private String docId;
    private String content;
    private double score;
    private String sourceUri;
    private String collection;

    /** 真实分数来源: reranker_relevance / rrf_fusion / rrf_fusion_rerank_degraded / dense_cosine / bm25。
     *  由实际执行的 rerank 状态决定, 不按请求 mode 谎报。 */
    private String scoreSource;
    /** 全链路排名溯源(rank=-1 表示该阶段未出现)。 */
    private int denseRank = -1;
    private int lexicalRank = -1;
    private int rrfRank = -1;
    private int rerankRank = -1;
    private int finalRank = -1;
    private Integer pageNo;
    private String headingPath;
}
