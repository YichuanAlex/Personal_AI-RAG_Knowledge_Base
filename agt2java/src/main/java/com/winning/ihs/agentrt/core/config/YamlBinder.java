package com.winning.ihs.agentrt.core.config;

import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.util.*;

/**
 * YAML 配置绑定器 — 从 application.yml 解析并填充 AgentRTProp 的各配置域。
 *
 * 独立出来以保持 AgentRTProp 只负责持有配置数据，解析逻辑委托给各子绑定器。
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

            // 加载 profile 文件（如 application-local.yml）并合并到 root
            // profile 优先级：System Property > Env > YAML 默认值
            String activeProfile = resolveActiveProfile(root);
            if (activeProfile != null && !activeProfile.isEmpty()) { // profile 非空时加载对应配置文件
                String profileFile = "application-" + activeProfile + ".yml"; // 构建 profile 文件名
                try (InputStream ps = AgentRTProp.class.getClassLoader().getResourceAsStream(profileFile)) {
                    if (ps != null) {
                        Map<String, Object> profileRoot = yaml.load(ps); // 解析 profile 配置文件
                        if (profileRoot != null) {
                            root.putAll(profileRoot); // 合并 profile 配置到主配置（覆盖同键）
                        }
                    }
                } catch (Exception e) {
                    // profile 文件不存在或格式错误，忽略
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
            ExtendedConfigBinder.bindDigitalSpace(props, root);

            // Tools
            ExtendedConfigBinder.bindTools(props, (Map<String, Object>) root.get("tools"));

            // Skills
            ExtendedConfigBinder.bindSkills(props, (Map<String, Object>) root.get("skills"));

            // Logs
            ExtendedConfigBinder.bindLogs(props, (Map<String, Object>) root.get("logs"));

            // Job
            ExtendedConfigBinder.bindJob(props, (Map<String, Object>) root.get("job"));

        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("Failed to load application.yml: " + e.getMessage(), e);
        }
    }

    private static String resolveActiveProfile(Map<String, Object> root) {
        String fromSystemProperty = firstProfile(System.getProperty("spring.profiles.active"));
        if (fromSystemProperty != null) return fromSystemProperty;
        String fromEnv = firstProfile(System.getenv("SPRING_PROFILES_ACTIVE"));
        if (fromEnv != null) return fromEnv;
        Object profileVal = root.get("profiles");
        if (profileVal instanceof Map<?, ?> pm) { // profiles: {active: xxx} 格式
            profileVal = pm.get("active");
        }
        if (profileVal == null) { // 兼容 spring.profiles.active 展平格式
            profileVal = root.get("spring.profiles.active");
        }
        if (profileVal instanceof String s) {
            return firstProfile(s);
        }
        return null;
    }

    private static String firstProfile(String value) {
        if (value == null || value.isBlank()) return null;
        String[] profiles = value.split(",");
        for (String profile : profiles) {
            String trimmed = profile.trim();
            if (!trimmed.isEmpty()) return trimmed;
        }
        return null;
    }
}