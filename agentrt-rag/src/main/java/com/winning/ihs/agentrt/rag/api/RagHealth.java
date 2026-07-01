package com.winning.ihs.agentrt.rag.api;

/**
 * RAG 模块健康状态。
 */
public record RagHealth(
        boolean embedderReady,          // embedding 服务是否就绪
        boolean vectorStoreReady,       // 向量库是否就绪
        boolean lexicalRetrieverReady,  // BM25 路是否就绪
        boolean rerankerReady,          // 重排服务是否就绪
        String providerInfo             // 当前 provider 信息摘要
) {
    /** 至少 embedding 或 BM25 之一可用即可检索（降级模式）。 */
    public boolean canRetrieve() {
        return (embedderReady && vectorStoreReady) || lexicalRetrieverReady;
    }
}
