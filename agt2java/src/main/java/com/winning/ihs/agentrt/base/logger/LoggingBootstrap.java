package com.winning.ihs.agentrt.base.logger;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.storage.RunDirResolver;
import java.util.List;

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
     * - 解析 active profile 并注入为系统属性（供配置绑定读取）
     * - 通过 AgentRTProp 读取 logs 配置
     * - 注入为 System Property，供 logback-spring.xml 使用
     */
    public static void bootstrapLoggingConfig(String[] args) {
        String profile = resolveActiveProfile(args);
        if (profile != null && !profile.isBlank() && System.getProperty("spring.profiles.active") == null) {
            System.setProperty("spring.profiles.active", profile);
        }

        AgentRTProp prop = AgentRTProp.INSTANCE;
        String appDir = prop.getLogs().getApp().getDir();
        String appFilename = prop.getLogs().getApp().getFilename();

        // dir 为空时从 deployment.rootDir 派生
        if (appDir == null || appDir.isBlank()) {
            appDir = RunDirResolver.resolveLogDir(prop).toString();
        }

        if (appDir != null && !appDir.isBlank()) {
            System.setProperty(SYS_LOG_DIR, appDir);
        }
        if (appFilename != null && !appFilename.isBlank()) {
            System.setProperty(SYS_LOG_FILENAME, appFilename);
        }
    }

    private static String resolveActiveProfile(String[] args) {
        if (args != null) {
            for (String arg : args) {
                if (arg == null) continue;
                if (arg.startsWith("--spring.profiles.active=")) {
                    String value = arg.substring("--spring.profiles.active=".length());
                    return firstProfile(value);
                }
            }
        }
        String fromProp = System.getProperty("spring.profiles.active");
        if (fromProp != null && !fromProp.isBlank()) return firstProfile(fromProp);
        String fromEnv = System.getenv("SPRING_PROFILES_ACTIVE");
        if (fromEnv != null && !fromEnv.isBlank()) return firstProfile(fromEnv);
        return "local";
    }

    private static String firstProfile(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        if (trimmed.isBlank()) return null;
        List<String> parts = List.of(trimmed.split(","));
        for (String p : parts) {
            String s = p.trim();
            if (!s.isBlank()) return s;
        }
        return null;
    }

    private LoggingBootstrap() {
    }
}
