package com.winning.ihs.agentrt.core.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.Environment;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Properties;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 从 Spring {@link Environment} 收集 {@code agentrt.*} 属性，构建 YAML 形态的根 Map，
 * 并委托现有 *ConfigBinder 绑定到 {@link AgentRTProp}（替代 {@link YamlBinder}）。
 */
public class PropertiesConfigurationBinder {

    private static final Logger log = LoggerFactory.getLogger(PropertiesConfigurationBinder.class);
    private static final String AGENTRT_PREFIX = "agentrt.";
    private static final String DEFAULT_CLASSPATH = "META-INF/agentrt/agentrt-default.properties";
    private static final String MODE_CLASSPATH_PATTERN = "META-INF/agentrt/agentrt-%s.properties";
    private static final Pattern BUNDLES_KEY = Pattern.compile("^bundles([.\\[]|$)");
    /** provider.models 下常见叶子键（含 kebab / snake），用于合并含点号的 model key */
    private static final Set<String> MODEL_LEAF_KEYS = Set.of(
            "id", "name", "apiId", "api_id", "api-id",
            "maxOutputTokens", "max_output_tokens", "max-output-tokens",
            "contextWindow", "context_window", "context-window",
            "reasoning", "thinking", "releaseDate", "release_date", "release-date",
            "capabilities");

    private PropertiesConfigurationBinder() {
    }

    public static void bind(Environment env, AgentRTProp props) {
        ExtendedConfigBinder.bindEnvVars(props);
        Map<String, Object> root = buildLegacyRootWithDefaults(env);
        if (containsBundlesConfig(env, root)) {
            log.warn("agentrt.bundles / legacy bundles configuration is deprecated and ignored; use agentrt.dgspace.* instead");
            root.remove("bundles");
        }
        bindFromRoot(props, root);
    }

    /**
     * 先加载 classpath 默认/MODE 配置，再叠加 Environment 中的 {@code agentrt.*}。
     * 避免部分 PropertySource 不可枚举时顶层 kebab 键（如 enabled-providers）绑定遗漏。
     */
    static Map<String, Object> buildLegacyRootWithDefaults(Environment env) {
        Map<String, Object> root = new LinkedHashMap<>();
        loadClasspathAgentrtPropertiesIntoRoot(DEFAULT_CLASSPATH, root, env);
        String mode = firstNonBlank(
                env != null ? env.getProperty("agentrt.mode") : null,
                stringLeaf(root, "mode"),
                "standalone");
        loadClasspathAgentrtPropertiesIntoRoot(MODE_CLASSPATH_PATTERN.formatted(mode), root, env);
        mergeEnvironmentAgentrtKeys(env, root);
        applyRootDirAlias(root);
        applyTopLevelAliases(root);
        applyScheduleAliases(root);
        return root;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> buildLegacyRootFromEnvironment(Environment env) {
        return buildLegacyRootWithDefaults(env);
    }

    private static void loadClasspathAgentrtPropertiesIntoRoot(String classpath, Map<String, Object> root, Environment env) {
        Resource resource = new ClassPathResource(classpath);
        if (!resource.exists()) {
            return;
        }
        try {
            Properties properties = PropertiesFiles.loadUtf8(resource);
            properties.forEach((key, value) -> {
                String name = String.valueOf(key);
                String raw = resolveConfigValue(env, String.valueOf(value));
                if (name.startsWith(AGENTRT_PREFIX)) {
                    putNested(root, name.substring(AGENTRT_PREFIX.length()), raw);
                } else if (name.startsWith("server.")) {
                    putNested(root, name, raw);
                }
            });
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load AgentRT classpath config: " + classpath, e);
        }
    }

    /** 解析 ${ENV:default}；classpath 直读时必须走 Environment，否则会原样绑定占位符导致 LLM 401 */
    static String resolveConfigValue(Environment env, String raw) {
        if (raw == null) {
            return null;
        }
        if (env instanceof ConfigurableEnvironment configurable) {
            return configurable.resolvePlaceholders(raw);
        }
        return raw;
    }

    private static void mergeEnvironmentAgentrtKeys(Environment env, Map<String, Object> root) {
        if (!(env instanceof ConfigurableEnvironment configurable)) {
            return;
        }
        for (PropertySource<?> propertySource : configurable.getPropertySources()) {
            if (!(propertySource instanceof EnumerablePropertySource<?> enumerable)) {
                continue;
            }
            for (String name : enumerable.getPropertyNames()) {
                if (name.startsWith(AGENTRT_PREFIX)) {
                    String logicalKey = name.substring(AGENTRT_PREFIX.length());
                    putNested(root, logicalKey, env.getProperty(name));
                } else if (name.startsWith("server.")) {
                    putNested(root, name, env.getProperty(name));
                }
            }
        }
    }

    private static String firstNonBlank(String... candidates) {
        if (candidates == null) {
            return null;
        }
        for (String candidate : candidates) {
            if (candidate != null && !candidate.isBlank()) {
                return candidate;
            }
        }
        return null;
    }

    private static String stringLeaf(Map<String, Object> root, String key) {
        Object value = root.get(key);
        return value instanceof String s && !s.isBlank() ? s : null;
    }

    @SuppressWarnings("unchecked")
    private static void bindFromRoot(AgentRTProp props, Map<String, Object> root) {
        InfraConfigBinder.bindRootDir(props, root);
        InfraConfigBinder.bindDatasources(props, root);
        InfraConfigBinder.bindServer(props, root);
        InfraConfigBinder.bindDeployment(props, root);
        InfraConfigBinder.bindStore(props, root);

        MemoryConfigBinder.bindMemory(props, (Map<String, Object>) root.get("memory"));
        ExtendedConfigBinder.bindCompaction(props, (Map<String, Object>) root.get("compaction"));
        MemoryConfigBinder.bindStability(props, (Map<String, Object>) root.get("stability"));
        ExtendedConfigBinder.bindUi(props, (Map<String, Object>) root.get("ui"));
        ExtendedConfigBinder.bindProviders(props, root);
        McpConfigBinder.bindMcpConfigs(props, root);
        ExtendedConfigBinder.bindAgents(props, (Map<String, Object>) root.get("agent"));
        ExtendedConfigBinder.bindPermission(props, (Map<String, Object>) root.get("permission"));
        // bindBundles intentionally skipped — legacy bundles deprecated
        ExtendedConfigBinder.bindAvatar(props, root);
        ExtendedConfigBinder.bindDgSpace(props, root);
        ExtendedConfigBinder.bindTools(props, (Map<String, Object>) root.get("tools"));
        ExtendedConfigBinder.bindSkills(props, (Map<String, Object>) root.get("skills"));
        ExtendedConfigBinder.bindLogs(props, (Map<String, Object>) root.get("logs"));
        ExtendedConfigBinder.bindJob(props, (Map<String, Object>) root.get("job"));
        ExtendedConfigBinder.bindRest(props, root);
    }

    @SuppressWarnings("unchecked")
    private static void putNested(Map<String, Object> root, String path, String rawValue) {
        if (path == null || path.isBlank()) {
            return;
        }
        List<String> segments = normalizeModelPathSegments(parsePathSegments(path));
        if (segments.isEmpty()) {
            return;
        }
        Map<String, Object> current = root;
        for (int i = 0; i < segments.size() - 1; i++) {
            String segment = segments.get(i);
            if (segment.isBlank()) {
                continue;
            }
            // 中间段保留原样（如 provider ID wxp-dashscope），避免误转为 wxp_dashscope
            String key = segment;
            Object next = current.get(key);
            if (!(next instanceof Map<?, ?>)) {
                next = new LinkedHashMap<String, Object>();
                current.put(key, next);
            }
            current = (Map<String, Object>) next;
        }
        String leafSegment = segments.get(segments.size() - 1);
        if (leafSegment.isBlank()) {
            return;
        }
        String leafKey = legacyMapKey(leafSegment);
        Object value = parseScalar(rawValue);
        current.put(leafKey, value);
    }

    /** 支持 {@code models[glm-5.1].id} 与 {@code models.glm-5.1.id} 两种写法 */
    static List<String> parsePathSegments(String path) {
        List<String> segments = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inBracket = false;
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            if (c == '[') {
                inBracket = true;
                if (!current.isEmpty()) {
                    segments.add(current.toString());
                    current.setLength(0);
                }
                continue;
            }
            if (c == ']') {
                inBracket = false;
                if (!current.isEmpty()) {
                    segments.add(current.toString());
                    current.setLength(0);
                }
                continue;
            }
            if (c == '.' && !inBracket) {
                if (!current.isEmpty()) {
                    segments.add(current.toString());
                    current.setLength(0);
                }
                continue;
            }
            current.append(c);
        }
        if (!current.isEmpty()) {
            segments.add(current.toString());
        }
        return segments;
    }

    /**
     * 将 {@code models.glm-5.1.id} 误拆后的 {@code [models, glm-5, 1, id]} 合并为 {@code [models, glm-5.1, id]}。
     */
    static List<String> normalizeModelPathSegments(List<String> segments) {
        if (segments == null || segments.size() < 3) {
            return segments == null ? List.of() : segments;
        }
        int modelsIdx = -1;
        for (int i = 0; i < segments.size(); i++) {
            if ("models".equals(segments.get(i))) {
                modelsIdx = i;
                break;
            }
        }
        if (modelsIdx < 0 || modelsIdx + 2 >= segments.size()) {
            return segments;
        }
        String leaf = segments.get(segments.size() - 1);
        String leafNormalized = legacyMapKey(leaf);
        if (!MODEL_LEAF_KEYS.contains(leaf) && !MODEL_LEAF_KEYS.contains(leafNormalized)) {
            return segments;
        }
        if (segments.size() == modelsIdx + 2) {
            return segments;
        }
        String modelKey = String.join(".", segments.subList(modelsIdx + 1, segments.size() - 1));
        List<String> normalized = new ArrayList<>(segments.subList(0, modelsIdx + 1));
        normalized.add(modelKey);
        normalized.add(leaf);
        return normalized;
    }

    private static void applyRootDirAlias(Map<String, Object> root) {
        Object value = root.get("root_dir");
        if (value != null) {
            root.put("rootDir", value);
        }
    }

    /** 顶层 kebab/snake 属性名 → 现有 *ConfigBinder 使用的 camelCase 键 */
    private static void applyTopLevelAliases(Map<String, Object> root) {
        aliasIfPresent(root, "enabled_providers", "enabledProviders");
        aliasIfPresent(root, "default_agent", "defaultAgent");
        aliasIfPresent(root, "small_model", "smallModel");
        aliasIfPresent(root, "mcp_search_threshold", "mcpSearchThreshold");
        aliasIfPresent(root, "cli_search_threshold", "cliSearchThreshold");
        aliasIfPresent(root, "rest_search_threshold", "restSearchThreshold");
    }

    private static void aliasIfPresent(Map<String, Object> root, String snake, String camel) {
        Object value = root.get(snake);
        if (value != null && !root.containsKey(camel)) {
            root.put(camel, value);
        }
    }

    /** schedule.long-term → schedule.longTerm，避免仅 kebab 键时绑定遗漏 */
    @SuppressWarnings("unchecked")
    private static void applyScheduleAliases(Map<String, Object> root) {
        Object memory = root.get("memory");
        if (!(memory instanceof Map<?, ?> memoryMap)) {
            return;
        }
        Object schedule = memoryMap.get("schedule");
        if (!(schedule instanceof Map<?, ?> scheduleMap)) {
            return;
        }
        Map<String, Object> scheduleTyped = (Map<String, Object>) scheduleMap;
        aliasNestedMap(scheduleTyped, "long-term", "longTerm");
        aliasNestedMap(scheduleTyped, "long_term", "longTerm");
    }

    private static void aliasNestedMap(Map<String, Object> parent, String from, String to) {
        Object value = parent.get(from);
        if (value != null && !parent.containsKey(to)) {
            parent.put(to, value);
        }
    }

    private static String legacyMapKey(String segment) {
        if (segment.contains("-")) {
            return segment.replace('-', '_');
        }
        return segment;
    }

    private static Object parseScalar(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if ("true".equalsIgnoreCase(trimmed)) {
            return Boolean.TRUE;
        }
        if ("false".equalsIgnoreCase(trimmed)) {
            return Boolean.FALSE;
        }
        if (trimmed.matches("-?\\d+")) {
            try {
                return Long.parseLong(trimmed);
            } catch (NumberFormatException ignored) {
                return trimmed;
            }
        }
        if (trimmed.matches("-?\\d+\\.\\d+")) {
            try {
                return Double.parseDouble(trimmed);
            } catch (NumberFormatException ignored) {
                return trimmed;
            }
        }
        return raw;
    }

    private static boolean containsBundlesConfig(Environment env, Map<String, Object> root) {
        if (root.containsKey("bundles")) {
            return true;
        }
        if (!(env instanceof ConfigurableEnvironment configurable)) {
            return false;
        }
        for (PropertySource<?> propertySource : configurable.getPropertySources()) {
            if (!(propertySource instanceof EnumerablePropertySource<?> enumerable)) {
                continue;
            }
            for (String name : enumerable.getPropertyNames()) {
                if (!name.startsWith(AGENTRT_PREFIX)) {
                    continue;
                }
                String logicalKey = name.substring(AGENTRT_PREFIX.length());
                if (BUNDLES_KEY.matcher(logicalKey).find()) {
                    return true;
                }
            }
        }
        return false;
    }
}
