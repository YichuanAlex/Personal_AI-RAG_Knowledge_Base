package com.winning.ihs.agentrt.core.config;

import java.util.Map;

/**
 * Memory 配置绑定器 — 适配新版 MemoryConfig 结构。
 * <p>
 * 新版 MemoryConfig 包含：enabled, EmbeddingConfig, PreloadConfig, PinConfig, WriteConfig, JobsConfig。
 * 旧版 schedule/rerank/daily/longTerm 属性已弃用，不再绑定。
 * <p>
 * 属性键名经 {@link PropertiesConfigurationBinder#putNested} 处理后叶子键做 kebab→snake 转换
 * （如 only-step → only_step），中间段保留原样。本绑定器同时检查 camelCase 与 snake_case 两种形式。
 */
class MemoryConfigBinder {

    /** 绑定 Memory 配置 — 绑定 enabled 及全部子配置（embedding/preload/pin/write/jobs） */
    static void bindMemory(AgentRTProp props, Map<String, Object> memMap) {
        if (memMap == null) return;
        MemoryConfig cfg = props.getMemory();

        // ── enabled ──
        if (memMap.get("enabled") instanceof Boolean b) cfg.setEnabled(b);

        // ── embedding ──
        Map<String, Object> embMap = sectionMap(memMap, "embedding");
        if (embMap != null) {
            MemoryConfig.EmbeddingConfig emb = cfg.getEmbedding();
            if (embMap.get("enabled") instanceof Boolean b) emb.setEnabled(b);
            if (embMap.get("model") instanceof String s) emb.setModel(s);
            if (embMap.get("dimension") instanceof Number n) emb.setDimension(n.intValue());
            if (embMap.get("endpoint") instanceof String s) emb.setEndpoint(s);
        }

        // ── preload ──
        Map<String, Object> preMap = sectionMap(memMap, "preload");
        if (preMap != null) {
            MemoryConfig.PreloadConfig pre = cfg.getPreload();
            if (preMap.get("enabled") instanceof Boolean b) pre.setEnabled(b);
            bindInt(preMap, pre::setOnlyStep, "onlyStep", "only_step");
            bindInt(preMap, pre::setMaxEntries, "maxEntries", "max_entries");
            bindInt(preMap, pre::setMaxTokens, "maxTokens", "max_tokens");
            bindInt(preMap, pre::setShortTermMaxEntries, "shortTermMaxEntries", "short_term_max_entries");
            bindDouble(preMap, pre::setShortTermMaxTokenRatio, "shortTermMaxTokenRatio", "short_term_max_token_ratio");
            if (preMap.get("includeArchived") instanceof Boolean b) pre.setIncludeArchived(b);
            else if (preMap.get("include_archived") instanceof Boolean b) pre.setIncludeArchived(b);
        }

        // ── pin ──
        Map<String, Object> pinMap = sectionMap(memMap, "pin");
        if (pinMap != null) {
            MemoryConfig.PinConfig pin = cfg.getPin();
            bindInt(pinMap, pin::setIdentityMaxTokens, "identityMaxTokens", "identity_max_tokens");
            bindInt(pinMap, pin::setOptionalPreferenceMaxTokens, "optionalPreferenceMaxTokens", "optional_preference_max_tokens");
        }

        // ── write ──
        Map<String, Object> wrMap = sectionMap(memMap, "write");
        if (wrMap != null) {
            MemoryConfig.WriteConfig wr = cfg.getWrite();
            bindInt(wrMap, wr::setMaxContentLength, "maxContentLength", "max_content_length");
            bindInt(wrMap, wr::setPortraitMaxContentLength, "portraitMaxContentLength", "portrait_max_content_length");
            bindDouble(wrMap, wr::setDeduplicationThreshold, "deduplicationThreshold", "deduplication_threshold");
        }

        // ── jobs ──
        Map<String, Object> jobsMap = sectionMap(memMap, "jobs");
        if (jobsMap != null) {
            bindExtract(cfg.getJobs().getExtract(), jobsMap);
            bindConsolidate(cfg.getJobs().getConsolidate(), jobsMap);
            bindMaintain(cfg.getJobs().getMaintain(), jobsMap);
        }
    }

    // ── jobs.extract ──
    private static void bindExtract(MemoryConfig.ExtractConfig ext, Map<String, Object> jobsMap) {
        Map<String, Object> m = sectionMap(jobsMap, "extract");
        if (m == null) return;
        if (m.get("enabled") instanceof Boolean b) ext.setEnabled(b);
        if (m.get("interval") instanceof String s) ext.setInterval(s);
        bindString(m, ext::setSessionWindow, "sessionWindow", "session_window");
        bindInt(m, ext::setMaxSessionsPerRun, "maxSessionsPerRun", "max_sessions_per_run");
        bindInt(m, ext::setJournalCapPerSession, "journalCapPerSession", "journal_cap_per_session");
        bindInt(m, ext::setJournalCapPerDay, "journalCapPerDay", "journal_cap_per_day");
        bindInt(m, ext::setLessonCapPerSession, "lessonCapPerSession", "lesson_cap_per_session");
        bindInt(m, ext::setLessonCapPerDay, "lessonCapPerDay", "lesson_cap_per_day");
        bindDouble(m, ext::setExtractionSimilarityThreshold, "extractionSimilarityThreshold", "extraction_similarity_threshold");
    }

    // ── jobs.consolidate ──
    private static void bindConsolidate(MemoryConfig.ConsolidateConfig con, Map<String, Object> jobsMap) {
        Map<String, Object> m = sectionMap(jobsMap, "consolidate");
        if (m == null) return;
        if (m.get("enabled") instanceof Boolean b) con.setEnabled(b);
        if (m.get("cron") instanceof String s) con.setCron(s);
        bindInt(m, con::setMinShortTermEntries, "minShortTermEntries", "min_short_term_entries");
        bindInt(m, con::setMinIntervalHours, "minIntervalHours", "min_interval_hours");
        bindInt(m, con::setActiveWriteProtectionDays, "activeWriteProtectionDays", "active_write_protection_days");
        bindInt(m, con::setMinEntriesToConsolidate, "minEntriesToConsolidate", "min_entries_to_consolidate");
        bindDouble(m, con::setRelevanceThreshold, "relevanceThreshold", "relevance_threshold");
    }

    // ── jobs.maintain ──
    private static void bindMaintain(MemoryConfig.MaintainConfig mnt, Map<String, Object> jobsMap) {
        Map<String, Object> m = sectionMap(jobsMap, "maintain");
        if (m == null) return;
        if (m.get("enabled") instanceof Boolean b) mnt.setEnabled(b);
        if (m.get("cron") instanceof String s) mnt.setCron(s);
        bindDouble(m, mnt::setArchiveConfidenceThreshold, "archiveConfidenceThreshold", "archive_confidence_threshold");
        bindInt(m, mnt::setArchiveMinAgeDays, "archiveMinAgeDays", "archive_min_age_days");
        bindInt(m, mnt::setDeleteArchivedAgeDays, "deleteArchivedAgeDays", "delete_archived_age_days");
        bindDouble(m, mnt::setDeduplicationThreshold, "deduplicationThreshold", "deduplication_threshold");
    }

    // ── 绑定稳定性超时配置 ──
    static void bindStability(AgentRTProp props, Map<String, Object> m) {
        if (m == null) return;
        StabilityConfig s = props.getStability();
        if (m.get("fetch_timeout") instanceof Number n) s.setFetchTimeout(n.intValue());
        if (m.get("stream_chunk_timeout") instanceof Number n) s.setStreamChunkTimeout(n.intValue());
        if (m.get("queue_timeout") instanceof Number n) s.setQueueTimeout(n.intValue());
        if (m.get("interaction_timeout") instanceof Number n) s.setInteractionTimeout(n.intValue());
        if (m.get("db_connection_timeout") instanceof Number n) s.setDbConnectionTimeout(n.intValue());
    }

    // ── 辅助方法 ──

    /** 取嵌套配置段 — 依次尝试多种键名形式（与 ExtendedConfigBinder.sectionMap 一致） */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> sectionMap(Map<String, Object> parent, String... keys) {
        if (parent == null) return null;
        for (String key : keys) {
            if (parent.get(key) instanceof Map<?, ?> m) {
                return (Map<String, Object>) m;
            }
        }
        return null;
    }

    /** 绑定 int 字段 — 先查 camelCase，再查 snake_case */
    private static void bindInt(Map<String, Object> m, java.util.function.IntConsumer setter, String camel, String snake) {
        if (m.get(camel) instanceof Number n) setter.accept(n.intValue());
        else if (m.get(snake) instanceof Number n) setter.accept(n.intValue());
    }

    /** 绑定 double 字段 — 先查 camelCase，再查 snake_case */
    private static void bindDouble(Map<String, Object> m, java.util.function.DoubleConsumer setter, String camel, String snake) {
        if (m.get(camel) instanceof Number n) setter.accept(n.doubleValue());
        else if (m.get(snake) instanceof Number n) setter.accept(n.doubleValue());
    }

    /** 绑定 String 字段 — 先查 camelCase，再查 snake_case */
    private static void bindString(Map<String, Object> m, java.util.function.Consumer<String> setter, String camel, String snake) {
        if (m.get(camel) instanceof String s) setter.accept(s);
        else if (m.get(snake) instanceof String s) setter.accept(s);
    }
}
