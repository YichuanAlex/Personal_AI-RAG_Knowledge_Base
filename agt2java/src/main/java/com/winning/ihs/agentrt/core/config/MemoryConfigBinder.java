package com.winning.ihs.agentrt.core.config;

import java.util.Map;

/**
 * Memory 配置绑定器 — 适配新版 MemoryConfig 结构。
 * <p>
 * 新版 MemoryConfig 包含：enabled, EmbeddingConfig, PreloadConfig, PinConfig, WriteConfig, JobsConfig。
 * 旧版 schedule/rerank/daily/longTerm 属性已弃用，不再绑定。
 */
class MemoryConfigBinder {

    /** 绑定顶层 Memory 配置 — 仅绑定 enabled 标志；子配置因无 setter 暂不支持外部覆盖 */
    static void bindMemory(AgentRTProp props, Map<String, Object> memMap) {
        if (memMap == null) return;
        if (memMap.get("enabled") instanceof Boolean b) props.getMemory().setEnabled(b);
        // 新版 MemoryConfig 的内部类（EmbeddingConfig, PreloadConfig, PinConfig, WriteConfig, JobsConfig）
        // 暂无 setter，后续如需外部配置覆盖需为各内部类添加 setter 方法。
        // 旧的 embedding/preload/rerank/schedule 绑定已移除。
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
