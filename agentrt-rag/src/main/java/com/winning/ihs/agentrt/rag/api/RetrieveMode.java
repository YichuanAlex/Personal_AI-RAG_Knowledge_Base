package com.winning.ihs.agentrt.rag.api;

import java.util.Map;

/**
 * 检索模式。
 */
public enum RetrieveMode {
    /** @deprecated 命名不实：实为 PG 全文检索（ts_rank），非真 BM25。用 {@link #LEXICAL_ONLY}。 */
    @Deprecated
    BM25_ONLY,
    /** 仅词法检索（PostgreSQL FTS / ts_rank，非真 BM25） */
    LEXICAL_ONLY,
    /** 仅向量检索 */
    VECTOR_ONLY,
    /** 向量 + PG_FTS + RRF 融合（默认，对齐记忆设计 §10） */
    HYBRID,
    /** hybrid + cross-encoder 重排 */
    HYBRID_RERANK
}
