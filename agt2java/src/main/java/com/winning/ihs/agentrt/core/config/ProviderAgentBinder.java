package com.winning.ihs.agentrt.core.config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
    * Provider 与 Agent 配置绑定器 — 负责 Provider/Agent/Bundle 配置的解析
    * 被 ExtendedConfigBinder 委托调用
 */
class ProviderAgentBinder {
    /** 绑定 Provider 配置 — 解析 enabledProviders/defaultAgent/model/smallModel 及每个 Provider 的详情 */
    @SuppressWarnings("unchecked")
    static void bindProviders(AgentRTProp props, Map<String, Object> root) {
        // 兼容驼峰和下划线两种键名格式；Properties 绑定可能为逗号分隔字符串
        List<?> providerList = asStringList(root.get("enabledProviders"));
        if (providerList == null) {
            providerList = asStringList(root.get("enabled_providers"));
        }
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
        Object mcpSearchThreshold = root.get("mcpSearchThreshold");
        if (mcpSearchThreshold == null) {
            mcpSearchThreshold = root.get("mcp-search-threshold");
        }
        if (mcpSearchThreshold instanceof Number n) {
            props.setMcpSearchThreshold(n.intValue());
        }
        Object cliSearchThreshold = root.get("cliSearchThreshold");
        if (cliSearchThreshold == null) {
            cliSearchThreshold = root.get("cli-search-threshold");
        }
        if (cliSearchThreshold instanceof Number n) {
            props.setCliSearchThreshold(n.intValue());
        }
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
                                else if (me.getKey() != null && !me.getKey().isBlank()) mc.setId(me.getKey());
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

    /** 绑定 Bundle 配置 — 从 bundles 列表解析每个 Bundle 的加载信息（legacy，已废弃） */
    @Deprecated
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
                    // git 配置
                    parseGitConfig(m, bc);
                    list.add(bc);
                }
            }
            props.setBundles(list);
        }
    }

    /** 绑定 Avatar 配置 — 从 YAML 的 avatar 段解析数字分身全局配置 */
    @SuppressWarnings("unchecked")
    static void bindAvatar(AgentRTProp props, Map<String, Object> root) {
        if (root == null) return;
        Map<String, Object> avatarMap = (Map<String, Object>) root.get("avatar");
        if (avatarMap == null) return;
        AvatarConfig ac = props.getAvatar();
        if (avatarMap.get("repoBaseUrl") instanceof String s) ac.setRepoBaseUrl(s);
        else if (avatarMap.get("repo_base_url") instanceof String s) ac.setRepoBaseUrl(s);
        if (avatarMap.get("cacheDir") instanceof String s) ac.setCacheDir(s);
        else if (avatarMap.get("cache_dir") instanceof String s) ac.setCacheDir(s);
        if (avatarMap.get("cacheTtl") instanceof Number n) ac.setCacheTtl(n.intValue());
        else if (avatarMap.get("cache_ttl") instanceof Number n) ac.setCacheTtl(n.intValue());
        if (avatarMap.get("maxCachedUsers") instanceof Number n) ac.setMaxCachedUsers(n.intValue());
        else if (avatarMap.get("max_cached_users") instanceof Number n) ac.setMaxCachedUsers(n.intValue());
        if (avatarMap.get("pullInterval") instanceof Number n) ac.setPullInterval(n.intValue());
        else if (avatarMap.get("pull_interval") instanceof Number n) ac.setPullInterval(n.intValue());
        ac.setAuth(parseAuthConfig(avatarMap));
    }

    @SuppressWarnings("unchecked")
    private static AvatarAuthConfig parseAuthConfig(Map<String, Object> map) {
        Map<String, Object> authMap = (Map<String, Object>) map.get("auth");
        if (authMap == null) return null;
        AvatarAuthConfig auth = new AvatarAuthConfig();
        if (authMap.get("username") instanceof String s) auth.setUsername(s);
        if (authMap.get("password") instanceof String s) auth.setPassword(s);
        return auth;
    }

    private static List<String> asStringList(Object raw) {
        if (raw instanceof List<?> list) {
            List<String> out = new ArrayList<>();
            for (Object item : list) {
                if (item instanceof String s && !s.isBlank()) {
                    out.add(s);
                }
            }
            return out.isEmpty() ? null : out;
        }
        if (raw instanceof String s && !s.isBlank()) {
            return Arrays.stream(s.split(","))
                    .map(String::trim)
                    .filter(part -> !part.isEmpty())
                    .toList();
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static void parseGitConfig(Map<String, Object> m, BundleConfig bc) {
        Map<String, Object> gitMap = (Map<String, Object>) m.get("git");
        if (gitMap == null) return;
        BundleGitConfig git = new BundleGitConfig();
        if (gitMap.get("url") instanceof String s) git.setUrl(s);
        if (gitMap.get("branch") instanceof String s) git.setBranch(s);
        git.setAuth(parseAuthConfig(gitMap));
        bc.setGit(git);
    }
}