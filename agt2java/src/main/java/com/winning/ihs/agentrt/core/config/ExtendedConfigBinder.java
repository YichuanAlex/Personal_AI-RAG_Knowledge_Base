package com.winning.ihs.agentrt.core.config;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
/**
    * 扩展配置绑定器 — 负责绑定 compaction/ui/providers/agents/permission/bundles/tools/skills/logs/job 等配置
    * 各方法对应一个配置域的解析逻辑，由 {@link PropertiesConfigurationBinder} 委托调用
 */
class ExtendedConfigBinder {
    /** 绑定 compaction 配置 — 处理自动压缩、裁剪和内存刷盘开关 */
    static void bindCompaction(AgentRTProp props, Map<String, Object> compMap) {
        if (compMap == null) return;
        if (compMap.get("auto") instanceof Boolean b) props.getCompaction().setAuto(b);
        if (compMap.get("prune") instanceof Boolean b) props.getCompaction().setPrune(b);
        // 兼容驼峰和下划线两种键名格式
        Map<String, Object> flushMap = (Map<String, Object>) compMap.get("memoryFlush");
        if (flushMap == null) flushMap = (Map<String, Object>) compMap.get("memory_flush"); // 下划线风格备选
        if (flushMap != null && flushMap.get("enabled") instanceof Boolean b) {
            props.getCompaction().getMemoryFlush().setEnabled(b);
        }
        // usePipeline 开关
        if (compMap.get("usePipeline") instanceof Boolean b) props.getCompaction().setUsePipeline(b);
        else if (compMap.get("use_pipeline") instanceof Boolean b) props.getCompaction().setUsePipeline(b);
        // ===== overflow 溢出检测 =====
        Map<String, Object> overflowMap = (Map<String, Object>) compMap.get("overflow");
        if (overflowMap != null) {
            if (overflowMap.get("preCheckRatio") instanceof Number n) props.getCompaction().getOverflow().setPreCheckRatio(n.doubleValue());
            else if (overflowMap.get("pre_check_ratio") instanceof Number n) props.getCompaction().getOverflow().setPreCheckRatio(n.doubleValue());
            if (overflowMap.get("postCheckRatio") instanceof Number n) props.getCompaction().getOverflow().setPostCheckRatio(n.doubleValue());
            else if (overflowMap.get("post_check_ratio") instanceof Number n) props.getCompaction().getOverflow().setPostCheckRatio(n.doubleValue());
        }
        // ===== toolBudget L1 工具结果预算 =====
        Map<String, Object> toolBudgetMap = (Map<String, Object>) compMap.get("toolBudget");
        if (toolBudgetMap == null) toolBudgetMap = (Map<String, Object>) compMap.get("tool_budget");
        if (toolBudgetMap != null) {
            if (toolBudgetMap.get("maxResultRatio") instanceof Number n) props.getCompaction().getToolBudget().setMaxResultRatio(n.doubleValue());
            else if (toolBudgetMap.get("max_result_ratio") instanceof Number n) props.getCompaction().getToolBudget().setMaxResultRatio(n.doubleValue());
            if (toolBudgetMap.get("maxResultChars") instanceof Number n) props.getCompaction().getToolBudget().setMaxResultChars(n.intValue());
            else if (toolBudgetMap.get("max_result_chars") instanceof Number n) props.getCompaction().getToolBudget().setMaxResultChars(n.intValue());
            if (toolBudgetMap.get("aggregateMaxChars") instanceof Number n) props.getCompaction().getToolBudget().setAggregateMaxChars(n.intValue());
            else if (toolBudgetMap.get("aggregate_max_chars") instanceof Number n) props.getCompaction().getToolBudget().setAggregateMaxChars(n.intValue());
            if (toolBudgetMap.get("inlinePreviewChars") instanceof Number n) props.getCompaction().getToolBudget().setInlinePreviewChars(n.intValue());
            else if (toolBudgetMap.get("inline_preview_chars") instanceof Number n) props.getCompaction().getToolBudget().setInlinePreviewChars(n.intValue());
        }
        // ===== snip L2 逐条截断 =====
        Map<String, Object> snipMap = (Map<String, Object>) compMap.get("snip");
        if (snipMap != null) {
            if (snipMap.get("softTrimThreshold") instanceof Number n) props.getCompaction().getSnip().setSoftTrimThreshold(n.doubleValue());
            else if (snipMap.get("soft_trim_threshold") instanceof Number n) props.getCompaction().getSnip().setSoftTrimThreshold(n.doubleValue());
            if (snipMap.get("hardTrimThreshold") instanceof Number n) props.getCompaction().getSnip().setHardTrimThreshold(n.doubleValue());
            else if (snipMap.get("hard_trim_threshold") instanceof Number n) props.getCompaction().getSnip().setHardTrimThreshold(n.doubleValue());
            if (snipMap.get("headTailChars") instanceof Number n) props.getCompaction().getSnip().setHeadTailChars(n.intValue());
            else if (snipMap.get("head_tail_chars") instanceof Number n) props.getCompaction().getSnip().setHeadTailChars(n.intValue());
            if (snipMap.get("protectedRecent") instanceof Number n) props.getCompaction().getSnip().setProtectedRecent(n.intValue());
            else if (snipMap.get("protected_recent") instanceof Number n) props.getCompaction().getSnip().setProtectedRecent(n.intValue());
            if (snipMap.get("cacheTtlMinutes") instanceof Number n) props.getCompaction().getSnip().setCacheTtlMinutes(n.intValue());
            else if (snipMap.get("cache_ttl_minutes") instanceof Number n) props.getCompaction().getSnip().setCacheTtlMinutes(n.intValue());
        }
        // ===== micro L3 微压缩 =====
        Map<String, Object> microMap = (Map<String, Object>) compMap.get("micro");
        if (microMap != null) {
            if (microMap.get("gapThresholdMinutes") instanceof Number n) props.getCompaction().getMicro().setGapThresholdMinutes(n.intValue());
            else if (microMap.get("gap_threshold_minutes") instanceof Number n) props.getCompaction().getMicro().setGapThresholdMinutes(n.intValue());
            if (microMap.get("compactableThreshold") instanceof Number n) props.getCompaction().getMicro().setCompactableThreshold(n.intValue());
            else if (microMap.get("compactable_threshold") instanceof Number n) props.getCompaction().getMicro().setCompactableThreshold(n.intValue());
            if (microMap.get("keepCompactable") instanceof Number n) props.getCompaction().getMicro().setKeepCompactable(n.intValue());
            else if (microMap.get("keep_compactable") instanceof Number n) props.getCompaction().getMicro().setKeepCompactable(n.intValue());
        }
        // ===== autoCompact L4 自动摘要 =====
        Map<String, Object> autoCompactMap = (Map<String, Object>) compMap.get("autoCompact");
        if (autoCompactMap == null) autoCompactMap = (Map<String, Object>) compMap.get("auto_compact");
        if (autoCompactMap != null) {
            if (autoCompactMap.get("summaryRatio") instanceof Number n) props.getCompaction().getAutoCompact().setSummaryRatio(n.doubleValue());
            else if (autoCompactMap.get("summary_ratio") instanceof Number n) props.getCompaction().getAutoCompact().setSummaryRatio(n.doubleValue());
            if (autoCompactMap.get("adaptiveMinChunkRatio") instanceof Number n) props.getCompaction().getAutoCompact().setAdaptiveMinChunkRatio(n.doubleValue());
            else if (autoCompactMap.get("adaptive_min_chunk_ratio") instanceof Number n) props.getCompaction().getAutoCompact().setAdaptiveMinChunkRatio(n.doubleValue());
            if (autoCompactMap.get("maxMessageRatio") instanceof Number n) props.getCompaction().getAutoCompact().setMaxMessageRatio(n.doubleValue());
            else if (autoCompactMap.get("max_message_ratio") instanceof Number n) props.getCompaction().getAutoCompact().setMaxMessageRatio(n.doubleValue());
            if (autoCompactMap.get("tailProtection") instanceof Number n) props.getCompaction().getAutoCompact().setTailProtection(n.intValue());
            else if (autoCompactMap.get("tail_protection") instanceof Number n) props.getCompaction().getAutoCompact().setTailProtection(n.intValue());
            if (autoCompactMap.get("maxConsecutiveFailures") instanceof Number n) props.getCompaction().getAutoCompact().setMaxConsecutiveFailures(n.intValue());
            else if (autoCompactMap.get("max_consecutive_failures") instanceof Number n) props.getCompaction().getAutoCompact().setMaxConsecutiveFailures(n.intValue());
            if (autoCompactMap.get("autoCompactBuffer") instanceof Number n) props.getCompaction().getAutoCompact().setAutoCompactBuffer(n.intValue());
            else if (autoCompactMap.get("auto_compact_buffer") instanceof Number n) props.getCompaction().getAutoCompact().setAutoCompactBuffer(n.intValue());
            if (autoCompactMap.get("maxCharsPerSummaryMsg") instanceof Number n) props.getCompaction().getAutoCompact().setMaxCharsPerSummaryMsg(n.intValue());
            else if (autoCompactMap.get("max_chars_per_summary_msg") instanceof Number n) props.getCompaction().getAutoCompact().setMaxCharsPerSummaryMsg(n.intValue());
            if (autoCompactMap.get("useLlmSummary") instanceof Boolean b) props.getCompaction().getAutoCompact().setUseLlmSummary(b);
            else if (autoCompactMap.get("use_llm_summary") instanceof Boolean b) props.getCompaction().getAutoCompact().setUseLlmSummary(b);
            if (autoCompactMap.get("useStructuralFallback") instanceof Boolean b) props.getCompaction().getAutoCompact().setUseStructuralFallback(b);
            else if (autoCompactMap.get("use_structural_fallback") instanceof Boolean b) props.getCompaction().getAutoCompact().setUseStructuralFallback(b);
        }
        // ===== emergency L5 紧急降级 =====
        Map<String, Object> emergencyMap = (Map<String, Object>) compMap.get("emergency");
        if (emergencyMap != null) {
            if (emergencyMap.get("foldThresholdChars") instanceof Number n) props.getCompaction().getEmergency().setFoldThresholdChars(n.intValue());
            else if (emergencyMap.get("fold_threshold_chars") instanceof Number n) props.getCompaction().getEmergency().setFoldThresholdChars(n.intValue());
            if (emergencyMap.get("keepEmergency") instanceof Number n) props.getCompaction().getEmergency().setKeepEmergency(n.intValue());
            else if (emergencyMap.get("keep_emergency") instanceof Number n) props.getCompaction().getEmergency().setKeepEmergency(n.intValue());
            if (emergencyMap.get("ptlRetryDiscardRatio") instanceof Number n) props.getCompaction().getEmergency().setPtlRetryDiscardRatio(n.doubleValue());
            else if (emergencyMap.get("ptl_retry_discard_ratio") instanceof Number n) props.getCompaction().getEmergency().setPtlRetryDiscardRatio(n.doubleValue());
            if (emergencyMap.get("ptlMaxRetries") instanceof Number n) props.getCompaction().getEmergency().setPtlMaxRetries(n.intValue());
            else if (emergencyMap.get("ptl_max_retries") instanceof Number n) props.getCompaction().getEmergency().setPtlMaxRetries(n.intValue());
        }
        // ===== recovery 恢复管道 =====
        Map<String, Object> recoveryMap = (Map<String, Object>) compMap.get("recovery");
        if (recoveryMap != null) {
            if (recoveryMap.get("maxFiles") instanceof Number n) props.getCompaction().getRecovery().setMaxFiles(n.intValue());
            else if (recoveryMap.get("max_files") instanceof Number n) props.getCompaction().getRecovery().setMaxFiles(n.intValue());
            if (recoveryMap.get("fileMaxTokens") instanceof Number n) props.getCompaction().getRecovery().setFileMaxTokens(n.intValue());
            else if (recoveryMap.get("file_max_tokens") instanceof Number n) props.getCompaction().getRecovery().setFileMaxTokens(n.intValue());
            if (recoveryMap.get("fileTotalBudget") instanceof Number n) props.getCompaction().getRecovery().setFileTotalBudget(n.intValue());
            else if (recoveryMap.get("file_total_budget") instanceof Number n) props.getCompaction().getRecovery().setFileTotalBudget(n.intValue());
            if (recoveryMap.get("maxSkills") instanceof Number n) props.getCompaction().getRecovery().setMaxSkills(n.intValue());
            else if (recoveryMap.get("max_skills") instanceof Number n) props.getCompaction().getRecovery().setMaxSkills(n.intValue());
            if (recoveryMap.get("skillMaxTokens") instanceof Number n) props.getCompaction().getRecovery().setSkillMaxTokens(n.intValue());
            else if (recoveryMap.get("skill_max_tokens") instanceof Number n) props.getCompaction().getRecovery().setSkillMaxTokens(n.intValue());
            if (recoveryMap.get("skillTotalBudget") instanceof Number n) props.getCompaction().getRecovery().setSkillTotalBudget(n.intValue());
            else if (recoveryMap.get("skill_total_budget") instanceof Number n) props.getCompaction().getRecovery().setSkillTotalBudget(n.intValue());
            if (recoveryMap.get("memorySearchCount") instanceof Number n) props.getCompaction().getRecovery().setMemorySearchCount(n.intValue());
            else if (recoveryMap.get("memory_search_count") instanceof Number n) props.getCompaction().getRecovery().setMemorySearchCount(n.intValue());
        }
        // ===== quality 质量校验 =====
        Map<String, Object> qualityMap = (Map<String, Object>) compMap.get("quality");
        if (qualityMap != null) {
            if (qualityMap.get("keywordCoverageRatio") instanceof Number n) props.getCompaction().getQuality().setKeywordCoverageRatio(n.doubleValue());
            else if (qualityMap.get("keyword_coverage_ratio") instanceof Number n) props.getCompaction().getQuality().setKeywordCoverageRatio(n.doubleValue());
        }
    }
    /** 绑定 UI 配置 — 处理时间线展示选项（推理摘要、工具展开等） */
    static void bindUi(AgentRTProp props, Map<String, Object> uiMap) {
        if (uiMap == null) return;
        Map<String, Object> timeline = (Map<String, Object>) uiMap.get("timeline");
        if (timeline != null) {
            if (boolVal(timeline, "showReasoningSummary", "show_reasoning_summary"))
                props.getUi().getTimeline().setShowReasoningSummary(true);
            if (boolVal(timeline, "expandShellTools", "expand_shell_tools"))
                props.getUi().getTimeline().setExpandShellTools(true);
            if (boolVal(timeline, "expandEditTools", "expand_edit_tools"))
                props.getUi().getTimeline().setExpandEditTools(true);
            if (timeline.get("reasoning_display") instanceof String s) props.getUi().getTimeline().setReasoningDisplay(s);
            else if (timeline.get("reasoningDisplay") instanceof String s) props.getUi().getTimeline().setReasoningDisplay(s);
        }
    }
    /** 绑定 Provider 配置 — 委托 ProviderAgentBinder 处理 */
    static void bindProviders(AgentRTProp props, Map<String, Object> root) {
        ProviderAgentBinder.bindProviders(props, root);
    }
    /** 绑定 Agent 配置 — 委托 ProviderAgentBinder 处理 */
    static void bindAgents(AgentRTProp props, Map<String, Object> agentMap) {
        ProviderAgentBinder.bindAgents(props, agentMap);
    }
    /** 绑定权限配置 — 将 YAML 中的权限规则映射解析到 PermissionConfig */
    @SuppressWarnings("unchecked")
    static void bindPermission(AgentRTProp props, Map<String, Object> permMap) {
        if (permMap == null) return;
        for (Map.Entry<String, Object> entry : permMap.entrySet()) {
            String domain = entry.getKey(); // 权限域名称（如 bash/edit/ext_dir）
            Object value = entry.getValue(); // 权限规则值（String 或 Map）
            if (value instanceof String s) { // 简单动作值（如 "allow"/"deny"）
                props.getPermission().getRules().put(domain, s);
            } else if (value instanceof Map<?, ?> m) { // pattern→action 或 action-sets 映射
                Object flattened = flattenPermissionActionScalars(m);
                if (flattened instanceof String action) {
                    props.getPermission().getRules().put(domain, action);
                } else if (flattened instanceof Map<?, ?> normalizedMap) {
                    props.getPermission().getRules().put(domain, normalizePermissionRule(normalizedMap));
                }
            }
        }
    }

    /** Properties 形态 {@code allow=* } 转为 YAML 等价的 action-sets 或简单动作 */
    @SuppressWarnings("unchecked")
    private static Object flattenPermissionActionScalars(Map<?, ?> raw) {
        if (raw.size() == 1) {
            Map.Entry<?, ?> only = raw.entrySet().iterator().next();
            String actionKey = String.valueOf(only.getKey());
            if (List.of("allow", "deny", "ask").contains(actionKey) && only.getValue() instanceof String s) {
                return "allow".equals(actionKey) && "*".equals(s.trim()) ? "allow"
                        : "deny".equals(actionKey) && "*".equals(s.trim()) ? "deny"
                        : "ask".equals(actionKey) && "*".equals(s.trim()) ? "ask"
                        : Map.of("*", s.trim());
            }
        }
        Map<String, Object> expanded = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : raw.entrySet()) {
            String key = String.valueOf(entry.getKey());
            Object val = entry.getValue();
            if (List.of("allow", "deny", "ask").contains(key) && val instanceof String s) {
                expanded.put(key, List.of(s));
            } else {
                expanded.put(key, val);
            }
        }
        return expanded;
    }
    /** 绑定 Bundle 配置 — 委托 ProviderAgentBinder 处理（legacy，已废弃） */
    @Deprecated
    static void bindBundles(AgentRTProp props, Map<String, Object> root) {
        ProviderAgentBinder.bindBundles(props, root);
    }
    /** 绑定 Rest 配置 — 从 YAML rest 段或顶层 restSearchThreshold 解析 */
    @SuppressWarnings("unchecked")
    static void bindRest(AgentRTProp props, Map<String, Object> root) {
        if (root == null) {
            return;
        }
        RestConfig cfg = props.getRest();
        Map<String, Object> restMap = (Map<String, Object>) root.get("rest");
        if (restMap != null) {
            if (restMap.get("enabled") instanceof Boolean b) {
                cfg.setEnabled(b);
            }
            Object threshold = restMap.get("searchThreshold");
            if (threshold == null) {
                threshold = restMap.get("search_threshold");
            }
            if (threshold instanceof Number n) {
                cfg.setSearchThreshold(n.intValue());
            }
            Object timeout = restMap.get("callTimeoutMs");
            if (timeout == null) {
                timeout = restMap.get("call_timeout_ms");
            }
            if (timeout instanceof Number n) {
                cfg.setCallTimeoutMs(n.intValue());
            }
            Object maxPartitions = restMap.get("maxPartitionsInPrompt");
            if (maxPartitions == null) {
                maxPartitions = restMap.get("max_partitions_in_prompt");
            }
            if (maxPartitions instanceof Number n) {
                cfg.setMaxPartitionsInPrompt(n.intValue());
            }
            Object cbThreshold = restMap.get("circuitBreakerThreshold");
            if (cbThreshold == null) {
                cbThreshold = restMap.get("circuit_breaker_threshold");
            }
            if (cbThreshold instanceof Number n) {
                cfg.setCircuitBreakerThreshold(n.intValue());
            }
            Object cbCooldown = restMap.get("circuitBreakerCooldownMs");
            if (cbCooldown == null) {
                cbCooldown = restMap.get("circuit_breaker_cooldown_ms");
            }
            if (cbCooldown instanceof Number n) {
                cfg.setCircuitBreakerCooldownMs(n.longValue());
            }
            bindRestAuth(cfg.getAuth(), (Map<String, Object>) restMap.get("auth"));
            Object gatewayBaseUrl = restMap.get("gatewayBaseUrl");
            if (gatewayBaseUrl == null) {
                gatewayBaseUrl = restMap.get("gateway_base_url");
            }
            if (gatewayBaseUrl instanceof String s) {
                cfg.setGatewayBaseUrl(s);
            }
            bindRestDefaultHeaders(cfg, restMap);
            bindRestConsul(cfg.getConsul(), (Map<String, Object>) restMap.get("consul"));
            bindRestSync(cfg.getSync(), (Map<String, Object>) restMap.get("sync"));
        }
        Object restSearchThreshold = root.get("restSearchThreshold");
        if (restSearchThreshold == null) {
            restSearchThreshold = root.get("rest-search-threshold");
        }
        if (restSearchThreshold instanceof Number n) {
            cfg.setSearchThreshold(n.intValue());
        }
    }

    @SuppressWarnings("unchecked")
    private static void bindRestAuth(RestAuthConfig auth, Map<String, Object> map) {
        if (map == null) {
            return;
        }
        if (map.get("enabled") instanceof Boolean b) {
            auth.setEnabled(b);
        }
        Object autoLogin = map.get("autoLogin");
        if (autoLogin == null) {
            autoLogin = map.get("auto_login");
        }
        if (autoLogin instanceof Boolean b) {
            auth.setAutoLogin(b);
        }
        Object loginUrl = map.get("loginUrl");
        if (loginUrl == null) {
            loginUrl = map.get("login_url");
        }
        if (loginUrl instanceof String s) {
            auth.setLoginUrl(s);
        }
        if (map.get("username") instanceof String s) {
            auth.setUsername(s);
        }
        if (map.get("password") instanceof String s) {
            auth.setPassword(s);
        }
        Object currentOrgId = map.get("currentOrgId");
        if (currentOrgId == null) {
            currentOrgId = map.get("current_org_id");
        }
        if (currentOrgId instanceof String s) {
            auth.setCurrentOrgId(s);
        }
        Object orgName = map.get("orgName");
        if (orgName == null) {
            orgName = map.get("org_name");
        }
        if (orgName instanceof String s) {
            auth.setOrgName(s);
        }
        Object hospitalSoid = map.get("hospitalSoid");
        if (hospitalSoid == null) {
            hospitalSoid = map.get("hospital_soid");
        }
        if (hospitalSoid == null) {
            hospitalSoid = map.get("hospitalSOID");
        }
        if (hospitalSoid instanceof String s) {
            auth.setHospitalSoid(s);
        }
        Object hospitalAreaId = map.get("hospitalAreaId");
        if (hospitalAreaId == null) {
            hospitalAreaId = map.get("hospital_area_id");
        }
        if (hospitalAreaId instanceof String s) {
            auth.setHospitalAreaId(s);
        }
        if (map.get("token") instanceof String s) {
            auth.setToken(s);
        }
        Object loginTimeout = map.get("loginTimeoutMs");
        if (loginTimeout == null) {
            loginTimeout = map.get("login_timeout_ms");
        }
        if (loginTimeout instanceof Number n) {
            auth.setLoginTimeoutMs(n.intValue());
        }
    }

    @SuppressWarnings("unchecked")
    private static void bindRestDefaultHeaders(RestConfig cfg, Map<String, Object> restMap) {
        Object raw = restMap.get("defaultHeaders");
        if (raw == null) {
            raw = restMap.get("default_headers");
        }
        if (!(raw instanceof Map<?, ?> map)) {
            return;
        }
        Map<String, String> headers = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (entry.getKey() != null && entry.getValue() != null) {
                headers.put(String.valueOf(entry.getKey()), String.valueOf(entry.getValue()));
            }
        }
        cfg.setDefaultHeaders(headers);
    }

    @SuppressWarnings("unchecked")
    private static void bindRestConsul(RestConsulConfig consul, Map<String, Object> map) {
        if (map == null) {
            return;
        }
        if (map.get("enabled") instanceof Boolean b) {
            consul.setEnabled(b);
        }
        if (map.get("host") instanceof String s) {
            consul.setHost(s);
        }
        if (map.get("port") instanceof Number n) {
            consul.setPort(n.intValue());
        }
        if (map.get("datacenter") instanceof String s) {
            consul.setDatacenter(s);
        } else if (map.get("dc") instanceof String s) {
            consul.setDatacenter(s);
        }
    }

    @SuppressWarnings("unchecked")
    private static void bindRestSync(RestSyncConfig sync, Map<String, Object> map) {
        if (map == null) {
            return;
        }
        if (map.get("enabled") instanceof Boolean b) {
            sync.setEnabled(b);
        }
        if (map.get("onStartup") instanceof Boolean b) {
            sync.setOnStartup(b);
        } else if (map.get("on_startup") instanceof Boolean b) {
            sync.setOnStartup(b);
        }
        if (map.get("discoverPartitions") instanceof Boolean b) {
            sync.setDiscoverPartitions(b);
        } else if (map.get("discover_partitions") instanceof Boolean b) {
            sync.setDiscoverPartitions(b);
        }
        Object interval = map.get("intervalMinutes");
        if (interval == null) {
            interval = map.get("interval_minutes");
        }
        if (interval instanceof Number n) {
            sync.setIntervalMinutes(n.intValue());
        }
        Object connect = map.get("connectTimeoutMs");
        if (connect == null) {
            connect = map.get("connect_timeout_ms");
        }
        if (connect instanceof Number n) {
            sync.setConnectTimeoutMs(n.intValue());
        }
        Object read = map.get("readTimeoutMs");
        if (read == null) {
            read = map.get("read_timeout_ms");
        }
        if (read instanceof Number n) {
            sync.setReadTimeoutMs(n.intValue());
        }
        if (map.get("swaggerPath") instanceof String s) {
            sync.setSwaggerPath(s);
        } else if (map.get("swagger_path") instanceof String s) {
            sync.setSwaggerPath(s);
        }
        if (map.get("swaggerResourcesPath") instanceof String s) {
            sync.setSwaggerResourcesPath(s);
        } else if (map.get("swagger_resources_path") instanceof String s) {
            sync.setSwaggerResourcesPath(s);
        }
        Object include = map.get("includePartitions");
        if (include == null) {
            include = map.get("include_partitions");
        }
        if (include instanceof List<?> list) {
            List<String> codes = new ArrayList<>();
            for (Object item : list) {
                if (item instanceof String s && !s.isBlank()) {
                    codes.add(s);
                }
            }
            sync.setIncludePartitions(codes);
        }
    }

    /** 绑定 Avatar 配置 — 委托 ProviderAgentBinder 处理 */
    static void bindAvatar(AgentRTProp props, Map<String, Object> root) {
        ProviderAgentBinder.bindAvatar(props, root);
    }
    /** 绑定数字空间配置 — 从 YAML 的 dgspace 段解析 repo_root、repos、sync、auth */
    @SuppressWarnings("unchecked")
    static void bindDgSpace(AgentRTProp props, Map<String, Object> root) {
        if (root == null) return;
        Map<String, Object> map = (Map<String, Object>) root.get("dgspace");
        if (map == null) return;

        DgSpaceConfig cfg = props.getDgSpace();
        if (map.get("repo_root") instanceof String s) cfg.setRepoRoot(s);

        Map<String, Object> syncMap = (Map<String, Object>) map.get("sync");
        if (syncMap != null) bindDgSpaceSync(cfg.getSync(), syncMap);

        Map<String, Object> reposMap = (Map<String, Object>) map.get("repos");
        if (reposMap != null) {
            Map<String, Object> systemMap = (Map<String, Object>) reposMap.get("system");
            if (systemMap != null) bindRepoConfig(systemMap, cfg.getSystem(), "system");
            Map<String, Object> agentsMap = (Map<String, Object>) reposMap.get("agents");
            if (agentsMap != null) bindRepoConfig(agentsMap, cfg.getAgents(), "agents");
            Map<String, Object> doppelMap = (Map<String, Object>) reposMap.get("doppel");
            if (doppelMap != null) bindDoppelRepoConfig(doppelMap, cfg.getDoppel());
        }

        cfg.setAuth(parseDgSpaceAuthConfig(map));
    }
    static void bindDgSpaceSync(DgSpaceSyncConfig sync, Map<String, Object> syncMap) {
        if (syncMap.get("pullInterval") instanceof Number n) sync.setPullInterval(n.intValue());
        else if (syncMap.get("pull_interval") instanceof Number n) sync.setPullInterval(n.intValue());
        if (syncMap.get("cacheTtl") instanceof Number n) sync.setCacheTtl(n.intValue());
        else if (syncMap.get("cache_ttl") instanceof Number n) sync.setCacheTtl(n.intValue());
        if (syncMap.get("maxCachedUsers") instanceof Number n) sync.setMaxCachedUsers(n.intValue());
        else if (syncMap.get("max_cached_users") instanceof Number n) sync.setMaxCachedUsers(n.intValue());
        if (syncMap.get("gitEnabled") instanceof Boolean b) sync.setGitEnabled(b);
        else if (syncMap.get("git_enabled") instanceof Boolean b) sync.setGitEnabled(b);
    }
    static void bindRepoConfig(Map<String, Object> repoMap, DgSpaceRepoConfig repo, String defaultLocal) {
        if (repoMap.get("enabled") instanceof Boolean b) repo.setEnabled(b);
        if (repoMap.get("url") instanceof String s) repo.setUrl(s);
        if (repoMap.get("branch") instanceof String s) repo.setBranch(s);
        if (repoMap.get("local") instanceof String s) repo.setLocal(s);
        else if (repo.getLocal() == null || repo.getLocal().isBlank()) repo.setLocal(defaultLocal);
    }
    static void bindDoppelRepoConfig(Map<String, Object> doppelMap, DgSpaceDoppelRepoConfig doppel) {
        if (doppelMap.get("enabled") instanceof Boolean b) doppel.setEnabled(b);
        if (doppelMap.get("baseUrl") instanceof String s) doppel.setBaseUrl(s);
        else if (doppelMap.get("base_url") instanceof String s) doppel.setBaseUrl(s);
        if (doppelMap.get("urlTemplate") instanceof String s) doppel.setUrlTemplate(s);
        else if (doppelMap.get("url_template") instanceof String s) doppel.setUrlTemplate(s);
        if (doppelMap.get("branch") instanceof String s) doppel.setBranch(s);
        if (doppelMap.get("local") instanceof String s) doppel.setLocal(s);
    }
    @SuppressWarnings("unchecked")
    static AvatarAuthConfig parseDgSpaceAuthConfig(Map<String, Object> map) {
        Map<String, Object> authMap = (Map<String, Object>) map.get("auth");
        if (authMap == null) return null;
        AvatarAuthConfig auth = new AvatarAuthConfig();
        if (authMap.get("username") instanceof String s) auth.setUsername(s);
        if (authMap.get("password") instanceof String s) auth.setPassword(s);
        return auth;
    }
    /** 绑定工具开关配置 — 将 YAML 中的工具启用/禁用标志映射到 ToolsConfig */
    static void bindTools(AgentRTProp props, Map<String, Object> toolsMap) {
        if (toolsMap == null) return;
        for (Map.Entry<String, Object> entry : toolsMap.entrySet()) {
            if (entry.getValue() instanceof Boolean b) {
                props.getTools().getFlags().put(entry.getKey(), b);
            }
        }
    }
    /** 绑定 Skills 配置 — 解析本地路径列表、远程 URL 列表和禁用外部标志 */
    static void bindSkills(AgentRTProp props, Map<String, Object> skillsMap) {
        if (skillsMap == null) return;
        SkillsConfig sc = props.getSkills();
        if (skillsMap.get("paths") instanceof List<?> pathsList) {
            List<String> paths = new ArrayList<>();
            for (Object p : pathsList) { if (p instanceof String s) paths.add(s); }
            sc.setPaths(paths);
        }
        if (skillsMap.get("urls") instanceof List<?> urlsList) {
            List<String> urls = new ArrayList<>();
            for (Object u : urlsList) { if (u instanceof String s) urls.add(s); }
            sc.setUrls(urls);
        }
        if (boolVal(skillsMap, "disableExternal", "disable_external")) sc.setDisableExternal(true);
    }
    /** 绑定日志配置 — 解析应用日志的存储路径和 LLM 观察开关 */
    static void bindLogs(AgentRTProp props, Map<String, Object> logsMap) {
        if (logsMap == null) return;
        Map<String, Object> appLog = (Map<String, Object>) logsMap.get("app");
        if (appLog != null) {
            if (appLog.get("dir") instanceof String s) props.getLogs().getApp().setDir(s);
            if (appLog.get("filename") instanceof String s) props.getLogs().getApp().setFilename(s);
        }
        Map<String, Object> llmLog = (Map<String, Object>) logsMap.get("llm");
        if (llmLog != null) {
            if (llmLog.get("chatModel") instanceof Boolean b) props.getLogs().getLlm().setChatModel(b);
            if (llmLog.get("http") instanceof Boolean b) props.getLogs().getLlm().setHttp(b);
        }
    }
    /** 绑定定时任务开关 — 解析 agentrt.job.enabled */
    static void bindJob(AgentRTProp props, Map<String, Object> jobMap) {
        if (jobMap == null) return;
        if (jobMap.get("enabled") instanceof Boolean b) props.getJob().setEnabled(b);
    }
    /** 从 Map 中读取布尔值，兼容驼峰和下划线两种键名格式 */
    static boolean boolVal(Map<String, Object> map, String camel, String snake) {
        Object v = map.get(camel); // 先尝试驼峰格式
        if (v == null) v = map.get(snake); // 再尝试下划线格式
        return v instanceof Boolean b && b;
    }
    /**
        * 规范化权限规则 — 将 YAML 中的 action-sets 格式转换为 pattern→action 映射
        * action-sets 格式：{allow: [pattern1, ...], deny: [pattern2, ...], ask: [pattern3, ...]}
        * 输出格式：{pattern1: "allow", pattern2: "deny", pattern3: "ask"}
        * 如果输入已经是 pattern→action 格式，则直接转换类型返回
     */
    @SuppressWarnings("unchecked")
    static Map<String, String> normalizePermissionRule(Map<?, ?> raw) {
        // 检测是否为 action-sets 格式（value 中包含 List 类型）
        boolean isActionSets = false;
        for (Object v : raw.values()) {
            if (v instanceof List) { isActionSets = true; break; }
        }
        // 不是 action-sets 格式，直接将 value 转为 String
        if (!isActionSets) {
            Map<String, String> result = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : raw.entrySet()) {
                result.put(String.valueOf(e.getKey()), String.valueOf(e.getValue()));
            }
            return result;
        }
        // 是 action-sets 格式，展开 allow/deny/ask 列表为 pattern→action 映射
        Map<String, String> result = new LinkedHashMap<>();
        List<String> denyList = raw.get("deny") instanceof List<?> l // 提取 deny 动作列表
                ? l.stream().map(String::valueOf).toList() : List.of();
        List<String> askList = raw.get("ask") instanceof List<?> l // 提取 ask 动作列表
                ? l.stream().map(String::valueOf).toList() : List.of();
        List<String> allowList = raw.get("allow") instanceof List<?> l // 提取 allow 动作列表
                ? l.stream().map(String::valueOf).toList() : List.of();
        // 按优先级展开：deny 最优先 → ask → allow（后者覆盖前者）
        for (String pattern : denyList) result.put(pattern, "deny");
        for (String pattern : askList) result.put(pattern, "ask");
        for (String pattern : allowList) result.put(pattern, "allow");
        return result;
    }
    /** 判断环境变量是否为 truthy 值（true/1） */
    private static boolean truthy(String key) {
        String value = System.getenv(key); // 读取指定环境变量
        if (value == null) return false; // 未设置则返回 false
        value = value.toLowerCase(); // 统一转小写判断
        return "true".equals(value) || "1".equals(value);
    }
    /** 绑定环境变量到 props — 读取 AGENTRT_EXPERIMENTAL 和 AGENTRT_EXPERIMENTAL_LSP_TOOL */
    static void bindEnvVars(AgentRTProp props) {
        props.experimental = truthy("AGENTRT_EXPERIMENTAL"); // 实验性功能开关
        props.lspTool = props.experimental || truthy("AGENTRT_EXPERIMENTAL_LSP_TOOL"); // LSP 工具开关（experimental 开启时也自动启用）
    }
}