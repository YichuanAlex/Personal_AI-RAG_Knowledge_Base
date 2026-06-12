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
     * - 通过 AgentRTProp 读取 logs 配置
     * - 注入为 System Property，供 logback-spring.xml 使用
     */
    public static void bootstrapLoggingConfig(String[] args) {
        String profiles = resolveActiveProfiles(args);
        if (profiles != null && !profiles.isBlank() && System.getProperty("spring.profiles.active") == null) {
            System.setProperty("spring.profiles.active", profiles);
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

    private LoggingBootstrap() {
    }
}
