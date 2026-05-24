package com.winning.ihs.agentrt.core.config;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Provider 与 Agent 配置绑定器 — 负责 YAML 中 Provider/Agent/Bundle 配置的解析。
 * 从 YamlBinder 提取，被 ExtendedConfigBinder 委托调用。
 */
class ProviderAgentBinder {
    /** 绑定 Provider 配置 — 解析 enabledProviders/defaultAgent/model/smallModel 及每个 Provider 的详情 */
    @SuppressWarnings("unchecked")
    static void bindProviders(AgentRTProp props, Map<String, Object> root) {
        // 兼容驼峰和下划线两种键名格式
        List<?> providerList = (List<?>) root.get("enabledProviders");
        if (providerList == null) providerList = (List<?>) root.get("enabled_providers"); // 下划线风格备选
        if (providerList != null) {
            List<String> providers = new ArrayList<>();
            for (Object item : providerList) {
                if (item instanceof String s) providers.add(s);
            }
            props.setEnabledProviders(providers);
        }
        // 解析 defaultAgent（兼容驼峰/下划线键名）
        if (root.get("defaultAgent") instanceof String s) props.setDefaultAgent(s);
        else if (root.get("default_agent") instanceof String s) props.setDefaultAgent(s); // 下划线风格备选
        // 解析默认模型配置
        if (root.get("model") instanceof String s) props.setModel(s);
        if (root.get("smallModel") instanceof String s) props.setSmallModel(s);
        // 解析各 Provider 详情配置
        Map<String, Object> providerMap = (Map<String, Object>) root.get("provider");
        if (providerMap != null) {
            for (Map.Entry<String, Object> entry : providerMap.entrySet()) {
                // 逐个解析 Provider 的 name/npm/options/models 配置
                String pid = entry.getKey(); // Provider 标识
                Object val = entry.getValue();
                if (val instanceof Map) {
                    Map<String, Object> pMap = (Map<String, Object>) val;
                    ProviderConfig config = new ProviderConfig();
                    if (pMap.get("name") instanceof String s) config.setName(s);
                    if (pMap.get("npm") instanceof String s) config.setNpm(s);
                    Map<String, Object> opts = (Map<String, Object>) pMap.get("options");
                    if (opts != null) {
                        Map<String, String> strOpts = new LinkedHashMap<>();
                        for (Map.Entry<String, Object> oe : opts.entrySet()) {
                            strOpts.put(oe.getKey(), String.valueOf(oe.getValue()));
                        }
                        config.setOptions(strOpts);
                    }
                    Map<String, Object> models = (Map<String, Object>) pMap.get("models");
                    if (models != null) {
                        Map<String, ProviderConfig.ModelConfig> modelConfigs = new LinkedHashMap<>();
                        for (Map.Entry<String, Object> me : models.entrySet()) {
                            Object mVal = me.getValue();
                            if (mVal instanceof Map) {
                                Map<String, Object> mm = (Map<String, Object>) mVal;
                                ProviderConfig.ModelConfig mc = new ProviderConfig.ModelConfig();
                                if (mm.get("id") instanceof String s) mc.setId(s);
                                if (mm.get("name") instanceof String s) mc.setName(s);
                                if (mm.get("apiId") instanceof String s) mc.setApiId(s);
                                if (mm.get("maxOutputTokens") instanceof Number n) mc.setMaxOutputTokens(n.intValue());
                                if (mm.get("contextWindow") instanceof Number n) mc.setContextWindow(n.intValue());
                                if (mm.get("reasoning") instanceof Boolean b) mc.setReasoning(b);
                                if (mm.get("thinking") instanceof Boolean b) mc.setThinking(b);
                                if (mm.get("releaseDate") instanceof String s) mc.setReleaseDate(s);
                                if (mm.get("capabilities") instanceof Map caps) mc.setCapabilities(caps);
                                modelConfigs.put(me.getKey(), mc);
                            }
                        }
                        config.setModels(modelConfigs);
                    }
                    props.getProvider().put(pid, config);
                }
            }
        }
    }

    /** 绑定 Agent 配置 — 解析各 Agent 的 enable/disable 状态 */
    static void bindAgents(AgentRTProp props, Map<String, Object> agentMap) {
        if (agentMap == null) return;
        for (Map.Entry<String, Object> entry : agentMap.entrySet()) {
            if (entry.getValue() instanceof Map m) {
                // enable/disable 互斥：disable=true 时设置 enable=false
                AgentConfig aoc = new AgentConfig();
                if (m.get("enable") instanceof Boolean b) aoc.setEnable(b);
                if (m.get("disable") instanceof Boolean b) aoc.setEnable(!b); // disable 是 enable 的反向
                props.getAgent().put(entry.getKey(), aoc);
            }
        }
    }

    /** 绑定 Bundle 配置 — 从 YAML 的 bundles 列表解析每个 Bundle 的加载信息 */
    static void bindBundles(AgentRTProp props, Map<String, Object> root) {
        if (root.get("bundles") instanceof List<?> bundleList) {
            List<BundleConfig> list = new ArrayList<>();
            for (Object item : bundleList) {
                if (item instanceof Map m) {
                    BundleConfig bc = new BundleConfig();
                    if (m.get("id") instanceof String s) bc.setId(s);
                    if (m.get("path") instanceof String s) bc.setPath(s);
                    if (m.get("enabled") instanceof Boolean b) bc.setEnabled(b);
                    if (m.get("priority") instanceof Number n) bc.setPriority(n.intValue());
                    // uiProtocol 也兼容下划线风格键名
                    if (m.get("uiProtocol") instanceof String s) bc.setUiProtocol(s);
                    else if (m.get("ui_protocol") instanceof String s) bc.setUiProtocol(s); // 下划线风格备选
                    list.add(bc);
                }
            }
            props.setBundles(list);
        }
    }
}