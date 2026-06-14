package com.winning.ihs.agentrt.core.config;

import java.util.Map;

/**
 * Memory 配置绑定器 — 适配新版 MemoryConfig 结构。
 * <p>
 * 新版 MemoryConfig 包含：enabled, EmbeddingConfig, PreloadConfig, PinConfig, WriteConfig, JobsConfig。
 * 旧版 schedule/rerank/daily/longTerm 属性已弃用，不再绑定。
 */
class MemoryConfigBinder {

    /** 绑定 Memory 配置 — 绑定 enabled 及 embedding 子配置 */
    static void bindMemory(AgentRTProp props, Map<String, Object> memMap) {
        if (memMap == null) return;
        MemoryConfig cfg = props.getMemory();
        if (memMap.get("enabled") instanceof Boolean b) cfg.setEnabled(b);

        // 绑定 embedding 子配置
        if (memMap.get("embedding") instanceof Map<?, ?> embMap) {
            MemoryConfig.EmbeddingConfig emb = cfg.getEmbedding();
            if (embMap.get("enabled") instanceof Boolean b) emb.setEnabled(b);
            if (embMap.get("model") instanceof String s) emb.setModel(s);
            if (embMap.get("dimension") instanceof Number n) emb.setDimension(n.intValue());
            if (embMap.get("endpoint") instanceof String s) emb.setEndpoint(s);
        }
    }

    /** 绑定稳定性超时配置 — 解析 LLM 请求/流式/排队/交互/数据库等各超时参数 */
    static void bindStability(AgentRTProp props, Map<String, Object> m) {
        if (m == null) return;
        StabilityConfig s = props.getStability();
        if (m.get("fetch_timeout") instanceof Number n) s.setFetchTimeout(n.intValue());
        if (m.get("stream_chunk_timeout") instanceof Number n) s.setStreamChunkTimeout(n.intValue());
        if (m.get("queue_timeout") instanceof Number n) s.setQueueTimeout(n.intValue());
        if (m.get("interaction_timeout") instanceof Number n) s.setInteractionTimeout(n.intValue());
        if (m.get("db_connection_timeout") instanceof Number n) s.setDbConnectionTimeout(n.intValue());
    }
}
