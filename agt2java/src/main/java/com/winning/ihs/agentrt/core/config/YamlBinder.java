package com.winning.ihs.agentrt.core.config;

import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.util.*;

/**
    * YAML 配置绑定器 — 从 application.yml 解析并填充 AgentRTProp 的各配置域
    * 独立出来以保持 AgentRTProp 只负责持有配置数据，解析逻辑委托给各子绑定器
 */
class YamlBinder {

    /** 将 application.yml（含 profile 覆盖）及环境变量解析后填入 props */
    @SuppressWarnings("unchecked")
    static void bind(AgentRTProp props) {
        // 先绑定环境变量（需要在 YAML 加载之前确定开关状态）
        ExtendedConfigBinder.bindEnvVars(props);
        try (InputStream is = AgentRTProp.class.getClassLoader().getResourceAsStream("application.yml")) { // 从类路径加载主配置文件
            if (is == null) {
                throw new RuntimeException("application.yml not found in classpath");
            }
            Yaml yaml = new Yaml(); // 创建 SnakeYAML 解析器
            Map<String, Object> root = yaml.load(is); // 解析 YAML 为顶层 Map
            if (root == null) {
                throw new RuntimeException("application.yml is empty");
            }

            // 加载 profile 文件（如 application-local.yml,e2e-standalone）并依次合并
            // profile 优先级：System Property > Env > YAML 默认值；多 profile 时后者覆盖前者
            String activeProfiles = resolveActiveProfiles(root);
            if (activeProfiles != null && !activeProfiles.isEmpty()) {
                Yaml yamlParser = yaml;
                for (String profile : activeProfiles.split(",")) {
                    String trimmed = profile.trim();
                    if (trimmed.isEmpty()) {
                        continue;
                    }
                    String profileFile = "application-" + trimmed + ".yml";
                    try (InputStream ps = AgentRTProp.class.getClassLoader().getResourceAsStream(profileFile)) {
                        if (ps != null) {
                            Map<String, Object> profileRoot = yamlParser.load(ps);
                            if (profileRoot != null) {
                                deepMerge(root, profileRoot);
                            }
                        }
                    } catch (Exception e) {
                        // profile 文件不存在或格式错误，忽略
                    }
                }
            }

            // Infra: rootDir, datasources, server, deployment, store
            InfraConfigBinder.bindRootDir(props, root);
            InfraConfigBinder.bindDatasources(props, root);
            InfraConfigBinder.bindServer(props, root);
            InfraConfigBinder.bindDeployment(props, root);
            InfraConfigBinder.bindStore(props, root);

            // Memory
            MemoryConfigBinder.bindMemory(props, (Map<String, Object>) root.get("memory"));

            // Compaction
            ExtendedConfigBinder.bindCompaction(props, (Map<String, Object>) root.get("compaction"));

            // Stability
            MemoryConfigBinder.bindStability(props, (Map<String, Object>) root.get("stability"));

            // UI
            ExtendedConfigBinder.bindUi(props, (Map<String, Object>) root.get("ui"));

            // Provider configs
            ExtendedConfigBinder.bindProviders(props, root);

            // MCP configs
            McpConfigBinder.bindMcpConfigs(props, root);

            // Agent overrides
            ExtendedConfigBinder.bindAgents(props, (Map<String, Object>) root.get("agent"));

            // Permission
            ExtendedConfigBinder.bindPermission(props, (Map<String, Object>) root.get("permission"));

            // Bundles
            ExtendedConfigBinder.bindBundles(props, root);

            // Avatar
            ExtendedConfigBinder.bindAvatar(props, root);

            // Digital space
            ExtendedConfigBinder.bindDgSpace(props, root);

            // Tools
            ExtendedConfigBinder.bindTools(props, (Map<String, Object>) root.get("tools"));

            // Skills
            ExtendedConfigBinder.bindSkills(props, (Map<String, Object>) root.get("skills"));

            // Logs
            ExtendedConfigBinder.bindLogs(props, (Map<String, Object>) root.get("logs"));

            // Job
            ExtendedConfigBinder.bindJob(props, (Map<String, Object>) root.get("job"));

            // Rest (Akso microservice catalog)
            ExtendedConfigBinder.bindRest(props, root);

        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("Failed to load application.yml: " + e.getMessage(), e);
        }
    }

    /** profile 覆盖主配置：同 key 的 Map 递归合并，避免 application-local.yml 局部 rest 段冲掉整段 auth/consul */
    @SuppressWarnings("unchecked")
    private static void deepMerge(Map<String, Object> base, Map<String, Object> overlay) {
        for (Map.Entry<String, Object> entry : overlay.entrySet()) {
            String key = entry.getKey();
            Object overlayVal = entry.getValue();
            Object baseVal = base.get(key);
            if (baseVal instanceof Map<?, ?> baseMap && overlayVal instanceof Map<?, ?> overlayMap) {
                Map<String, Object> merged = new LinkedHashMap<>((Map<String, Object>) baseMap);
                deepMerge(merged, (Map<String, Object>) overlayMap);
                base.put(key, merged);
            } else {
                base.put(key, overlayVal);
            }
        }
    }

    private static String resolveActiveProfiles(Map<String, Object> root) {
        String fromSystemProperty = System.getProperty("spring.profiles.active");
        if (fromSystemProperty != null && !fromSystemProperty.isBlank()) {
            return fromSystemProperty.trim();
        }
        String fromEnv = System.getenv("SPRING_PROFILES_ACTIVE");
        if (fromEnv != null && !fromEnv.isBlank()) {
            return fromEnv.trim();
        }
        Object profileVal = root.get("profiles");
        if (profileVal instanceof Map<?, ?> pm) {
            profileVal = pm.get("active");
        }
        if (profileVal == null && root.get("spring") instanceof Map<?, ?> spring) {
            Object profiles = spring.get("profiles");
            if (profiles instanceof Map<?, ?> pm) {
                profileVal = pm.get("active");
            }
        }
        if (profileVal == null) {
            profileVal = root.get("spring.profiles.active");
        }
        if (profileVal instanceof String s && !s.isBlank()) {
            return s.trim();
        }
        return null;
    }
}