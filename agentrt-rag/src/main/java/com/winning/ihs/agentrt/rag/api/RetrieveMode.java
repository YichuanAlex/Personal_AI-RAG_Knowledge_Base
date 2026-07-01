package com.winning.ihs.agentrt.rag.api;

import java.util.Map;

/**
 * 检索模式。
 */
public enum RetrieveMode {
    /** 仅向量检索 */
    VECTOR_ONLY,
    /** 向量 + BM25 + RRF 融合（默认，对齐记忆设计 §10） */
    HYBRID,
    /** hybrid + cross-encoder 重排 */
    HYBRID_RERANK
}
