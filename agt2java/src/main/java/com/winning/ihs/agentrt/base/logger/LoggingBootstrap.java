package com.winning.ihs.agentrt.base.logger;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.storage.RunDirResolver;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Properties;

/**
 * 日志启动配置整合器。
 * 在 Spring Boot 启动前读取 AgentRTProp 中的日志配置并注入系统属性，
 * 供 logback-spring.xml 使用。
 */
public class LoggingBootstrap {
    private static final String SYS_LOG_DIR = "agentrt.logs.app.dir";
    private static final String SYS_LOG_FILENAME = "agentrt.logs.app.filename";

    /**
     * 启动前整合日志配置：
     * - 解析 active profile 并注入为系统属性（供 Spring 与 application-{profile}.yml 读取）
     * - 在 Spring 绑定前从 classpath 读取 agentrt.root-dir，确保日志目录在启动时即正确
     * - 通过 AgentRTProp 读取 logs 配置
     * - 注入为 System Property，供 logback-spring.xml 使用
     */
    public static void bootstrapLoggingConfig(String[] args) {
        String profiles = resolveActiveProfiles(args);
        if (profiles != null && !profiles.isBlank() && System.getProperty("spring.profiles.active") == null) {
            System.setProperty("spring.profiles.active", profiles);
        }

        // 在 Spring 绑定前从 classpath 读取 rootDir，修正默认 ".run" 相对路径问题
        String earlyRootDir = resolveRootDirFromClasspath(profiles);
        if (earlyRootDir != null && !earlyRootDir.isBlank()) {
            AgentRTProp.INSTANCE.setRootDir(earlyRootDir);
        }

        AgentRTProp prop = AgentRTProp.INSTANCE;
        String appDir = RunDirResolver.resolveLogDir(prop).toString();
        String appFilename = prop.getLogs().getApp().getFilename();

        System.setProperty(SYS_LOG_DIR, appDir);
        if (appFilename != null && !appFilename.isBlank()) {
            System.setProperty(SYS_LOG_FILENAME, appFilename);
        }
    }

    private static String resolveActiveProfiles(String[] args) {
        if (args != null) {
            for (String arg : args) {
                if (arg == null) {
                    continue;
                }
                if (arg.startsWith("--spring.profiles.active=")) {
                    return arg.substring("--spring.profiles.active=".length()).trim();
                }
            }
        }
        String fromProp = System.getProperty("spring.profiles.active");
        if (fromProp != null && !fromProp.isBlank()) {
            return fromProp.trim();
        }
        String fromEnv = System.getenv("SPRING_PROFILES_ACTIVE");
        if (fromEnv != null && !fromEnv.isBlank()) {
            return fromEnv.trim();
        }
        String fromYaml = readProfilesActiveFromApplicationYaml();
        if (fromYaml != null) {
            return fromYaml;
        }
        return readProfilesActiveFromApplicationProperties();
    }

    @SuppressWarnings("unchecked")
    private static String readProfilesActiveFromApplicationYaml() {
        try (InputStream is = LoggingBootstrap.class.getClassLoader().getResourceAsStream("application.yml")) {
            if (is == null) {
                return null;
            }
            Map<String, Object> root = new Yaml().load(is);
            if (root == null) {
                return null;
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
            if (profileVal instanceof String s && !s.isBlank()) {
                return s.trim();
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static String readProfilesActiveFromApplicationProperties() {
        try (InputStream is = LoggingBootstrap.class.getClassLoader().getResourceAsStream("application.properties")) {
            if (is == null) {
                return null;
            }
            Properties props = new Properties();
            props.load(new InputStreamReader(is, StandardCharsets.UTF_8));
            String active = props.getProperty("spring.profiles.active");
            if (active != null && !active.isBlank()) {
                return active.trim();
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    // ===== rootDir 早期解析（Spring 绑定前） =====

    /**
     * 从 classpath 属性文件按优先级读取 agentrt.root-dir。
     * 优先级：defaults < mode < application < profile-specific（与 Spring 合并逻辑一致）。
     * 避免 AgentRTProp 默认 ".run" 在 Spring 绑定前被 RunDirResolver 解析为错误路径。
     */
    static String resolveRootDirFromClasspath(String profiles) {
        // 1. agentrt-default.properties（最低优先级）
        String rootDir = readClasspathProperty("agentrt/agentrt-default.properties", "agentrt.root-dir");

        // 2. agentrt-{mode}.properties
        String mode = readClasspathProperty("agentrt/agentrt-default.properties", "agentrt.mode");
        if (mode == null) mode = "standalone";
        String modeDir = readClasspathProperty("agentrt/agentrt-" + mode + ".properties", "agentrt.root-dir");
        if (modeDir != null) rootDir = modeDir;

        // 3. application.properties
        String appDir = readClasspathProperty("application.properties", "agentrt.root-dir");
        if (appDir != null) rootDir = appDir;

        // 4. application-{profile}.properties（最高优先级）
        if (profiles != null && !profiles.isBlank()) {
            for (String profile : profiles.split(",")) {
                String p = profile.trim();
                if (p.isBlank()) continue;
                String profileDir = readClasspathProperty("application-" + p + ".properties", "agentrt.root-dir");
                if (profileDir != null) rootDir = profileDir;
            }
        }

        return rootDir;
    }

    /** 从 classpath 属性文件读取指定 key 的值 */
    private static String readClasspathProperty(String classpath, String key) {
        try (InputStream is = LoggingBootstrap.class.getClassLoader().getResourceAsStream(classpath)) {
            if (is == null) return null;
            Properties props = new Properties();
            props.load(new InputStreamReader(is, StandardCharsets.UTF_8));
            String value = props.getProperty(key);
            return (value != null && !value.isBlank()) ? value.trim() : null;
        } catch (Exception e) {
            return null;
        }
    }

    private LoggingBootstrap() {
    }
}
