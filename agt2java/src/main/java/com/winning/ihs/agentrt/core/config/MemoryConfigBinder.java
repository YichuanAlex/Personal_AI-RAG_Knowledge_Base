package com.winning.ihs.agentrt.core.config;

import java.util.Map;

/**
    * Memory 配置绑定器 — embedding/preload/rerank/schedule/daily/longTerm/stability
    * 从 YamlBinder 提取
 */
class MemoryConfigBinder {

    /** 绑定顶层 Memory 配置 — 解析 enabled 标志并委托子方法绑定各子配置 */
    static void bindMemory(AgentRTProp props, Map<String, Object> memMap) {
        if (memMap == null) return;
        if (memMap.get("enabled") instanceof Boolean b) props.getMemory().setEnabled(b);
        bindEmbedding(props, (Map<String, Object>) memMap.get("embedding"));
        bindPreload(props, (Map<String, Object>) memMap.get("preload"));
        bindRerank(props, (Map<String, Object>) memMap.get("rerank"));
        bindSchedule(props, (Map<String, Object>) memMap.get("schedule"));
    }

    /** 绑定 Embedding 配置 — 解析嵌入向量模型提供商、名称、维度、权重和引用模式 */
    private static void bindEmbedding(AgentRTProp props, Map<String, Object> m) {
        if (m == null) return;
        MemoryConfig.EmbeddingConfig e = props.getMemory().getEmbedding();
        if (m.get("enabled") instanceof Boolean b) e.setEnabled(b);
        if (m.get("provider") instanceof String s) e.setProvider(s);
        if (m.get("model") instanceof String s) e.setModel(s);
        if (m.get("dimensions") instanceof Number n) e.setDimensions(n.intValue());
        if (m.get("weight") instanceof Number n) e.setWeight(n.doubleValue());
        if (m.get("citations") instanceof String s) e.setCitations(s);
        if (m.get("readTimeoutSeconds") instanceof Number n) e.setReadTimeoutSeconds(n.intValue());
        else if (m.get("read_timeout_seconds") instanceof Number n) e.setReadTimeoutSeconds(n.intValue());
    }

    /** 绑定 Preload 配置 — 解析预加载开关、最大 token 数和最大条目数（兼容驼峰/下划线键名） */
    private static void bindPreload(AgentRTProp props, Map<String, Object> m) {
        if (m == null) return;
        MemoryConfig.PreloadConfig p = props.getMemory().getPreload();
        if (m.get("enabled") instanceof Boolean b) p.setEnabled(b);
        if (m.get("includeGlobal") instanceof Boolean b) p.setIncludeGlobal(b);
        else if (m.get("include_global") instanceof Boolean b) p.setIncludeGlobal(b);
        if (m.get("maxTokens") instanceof Number n) p.setMaxTokens(n.intValue());
        else if (m.get("max_tokens") instanceof Number n) p.setMaxTokens(n.intValue());
        if (m.get("maxEntries") instanceof Number n) p.setMaxEntries(n.intValue());
        else if (m.get("max_entries") instanceof Number n) p.setMaxEntries(n.intValue());
    }

    /** 绑定 Rerank 配置 — 解析重排序模型提供商和名称 */
    private static void bindRerank(AgentRTProp props, Map<String, Object> m) {
        if (m == null) return;
        MemoryConfig.RerankConfig r = props.getMemory().getRerank();
        if (m.get("enabled") instanceof Boolean b) r.setEnabled(b);
        if (m.get("provider") instanceof String s) r.setProvider(s);
        if (m.get("model") instanceof String s) r.setModel(s);
    }

    /** 绑定 Schedule 配置 — 解析日常和长期记忆调度参数 */
    private static void bindSchedule(AgentRTProp props, Map<String, Object> m) {
        if (m == null) return;
        bindDailyConfig((Map<String, Object>) m.get("daily"), props.getMemory().getSchedule().getDaily());
        Map<String, Object> lt = (Map<String, Object>) m.get("longTerm");
        if (lt == null) lt = (Map<String, Object>) m.get("long_term");
        if (lt == null) lt = (Map<String, Object>) m.get("long-term");
        bindLongTermConfig(lt, props.getMemory().getSchedule().getLongTerm());
    }

    /** 绑定日常记忆调度配置 — 解析间隔、回溯窗口和最大会话数（兼容驼峰/下划线键名） */
    private static void bindDailyConfig(Map<String, Object> m, MemoryConfig.DailyConfig dc) {
        if (m == null) return;
        if (m.get("enabled") instanceof Boolean b) dc.setEnabled(b);
        if (m.get("intervalMinutes") instanceof Number n) dc.setIntervalMinutes(n.intValue());
        else if (m.get("interval_minutes") instanceof Number n) dc.setIntervalMinutes(n.intValue());
        if (m.get("lookbackHours") instanceof Number n) dc.setLookbackHours(n.intValue());
        else if (m.get("lookback_hours") instanceof Number n) dc.setLookbackHours(n.intValue());
        if (m.get("maxSessionsPerRun") instanceof Number n) dc.setMaxSessionsPerRun(n.intValue());
        else if (m.get("max_sessions_per_run") instanceof Number n) dc.setMaxSessionsPerRun(n.intValue());
        if (m.get("maxMessageSnippets") instanceof Number n) dc.setMaxMessageSnippets(n.intValue());
        else if (m.get("max_message_snippets") instanceof Number n) dc.setMaxMessageSnippets(n.intValue());
        if (m.get("maxSnippetChars") instanceof Number n) dc.setMaxSnippetChars(n.intValue());
        else if (m.get("max_snippet_chars") instanceof Number n) dc.setMaxSnippetChars(n.intValue());
        if (m.get("maxContentChars") instanceof Number n) dc.setMaxContentChars(n.intValue());
        else if (m.get("max_content_chars") instanceof Number n) dc.setMaxContentChars(n.intValue());
        if (m.get("maxDescriptionChars") instanceof Number n) dc.setMaxDescriptionChars(n.intValue());
        else if (m.get("max_description_chars") instanceof Number n) dc.setMaxDescriptionChars(n.intValue());
        if (m.get("extractorPreviewChars") instanceof Number n) dc.setExtractorPreviewChars(n.intValue());
        else if (m.get("extractor_preview_chars") instanceof Number n) dc.setExtractorPreviewChars(n.intValue());
        if (m.get("skipIfUnchanged") instanceof Boolean b) dc.setSkipIfUnchanged(b);
        else if (m.get("skip_if_unchanged") instanceof Boolean b) dc.setSkipIfUnchanged(b);
    }

    /** 绑定长期记忆调度配置 — 解析间隔、回溯窗口和最大会话数（兼容驼峰/下划线键名） */
    private static void bindLongTermConfig(Map<String, Object> m, MemoryConfig.LongTermConfig ltc) {
        if (m == null) return;
        if (m.get("enabled") instanceof Boolean b) ltc.setEnabled(b);
        if (m.get("intervalMinutes") instanceof Number n) ltc.setIntervalMinutes(n.intValue());
        else if (m.get("interval_minutes") instanceof Number n) ltc.setIntervalMinutes(n.intValue());
        if (m.get("lookbackHours") instanceof Number n) ltc.setLookbackHours(n.intValue());
        else if (m.get("lookback_hours") instanceof Number n) ltc.setLookbackHours(n.intValue());
        if (m.get("maxSessionsPerRun") instanceof Number n) ltc.setMaxSessionsPerRun(n.intValue());
        else if (m.get("max_sessions_per_run") instanceof Number n) ltc.setMaxSessionsPerRun(n.intValue());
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