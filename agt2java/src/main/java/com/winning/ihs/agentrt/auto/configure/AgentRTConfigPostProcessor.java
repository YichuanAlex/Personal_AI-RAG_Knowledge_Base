package com.winning.ihs.agentrt.auto.configure;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.PropertiesConfigurationBinder;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourcePropertySource;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 加载 {@code agentrt/*.properties} 与外置 {@code config/agentrt.properties}，
 * 替代 thin jar 内嵌 {@code application.properties} 的 {@code spring.config.import}（S1 不污染宿主）。
 * <p>
 * 同模块 S3 启动时 SPI 可能不触发，由 {@link AgentRTEnvironmentInitializer} 显式调用。
 */
public class AgentRTConfigPostProcessor implements EnvironmentPostProcessor, Ordered {

    static final String DEFAULT_RESOURCE = "agentrt/agentrt-default.properties";
    static final String MODE_RESOURCE_PATTERN = "agentrt/agentrt-%s.properties";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        System.err.println("[AgentRT-ConfigEPP] SPI invoked, calling applyAgentRtEnvironment");
        AgentRTEnvironmentInitializer.applyAgentRtEnvironment(environment);
        System.err.println("[AgentRT-ConfigEPP] applyAgentRtEnvironment completed");
    }

    static void loadAgentRtProperties(ConfigurableEnvironment environment) {
        addClasspathProperties(environment, DEFAULT_RESOURCE, "agentrtDefaults");
        String mode = environment.getProperty("agentrt.mode", "standalone");
        addClasspathProperties(environment, MODE_RESOURCE_PATTERN.formatted(mode), "agentrtMode");
        addExternalProperties(environment);
        applyDiskStoreSpringExcludes(environment);
        PropertiesConfigurationBinder.bind(environment, AgentRTProp.INSTANCE);
    }

    /** disk 模式：关闭 Spring Boot 默认 JDBC/JPA 自动配置，避免无库时仍尝试建连。 */
    private static void applyDiskStoreSpringExcludes(ConfigurableEnvironment environment) {
        if (!isDiskStore(environment.getProperty("agentrt.store", "db"))) {
            return;
        }
        if (environment.getPropertySources().contains("agentrtDiskStoreExcludes")) {
            return;
        }
        String bootExcludes = String.join(",",
                "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration",
                "org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration",
                "org.springframework.boot.autoconfigure.sql.init.SqlInitializationAutoConfiguration");
        String existing = environment.getProperty("spring.autoconfigure.exclude", "");
        if (existing != null && !existing.isBlank()) {
            bootExcludes = existing.strip() + "," + bootExcludes;
        }
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("spring.autoconfigure.exclude", bootExcludes);
        environment.getPropertySources().addFirst(new MapPropertySource("agentrtDiskStoreExcludes", props));
    }

    private static boolean isDiskStore(String store) {
        if (store == null || store.isBlank()) {
            return false;
        }
        return switch (store.trim().toLowerCase()) {
            case "disk", "file", "fs" -> true;
            default -> false;
        };
    }

    private static void addClasspathProperties(ConfigurableEnvironment environment, String classpath, String sourceName) {
        if (environment.getPropertySources().contains(sourceName)) {
            return;
        }
        Resource resource = new ClassPathResource(classpath);
        if (!resource.exists()) {
            return;
        }
        try {
            environment.getPropertySources().addLast(new ResourcePropertySource(sourceName, resource));
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load AgentRT config: " + classpath, e);
        }
    }

    private static void addExternalProperties(ConfigurableEnvironment environment) {
        if (environment.getPropertySources().contains("agentrtExternal")) {
            return;
        }
        String configHome = environment.getProperty("AGENTRT_CONFIG_HOME", "./config");
        Path file = Path.of(configHome, "agentrt.properties");
        Resource resource = new FileSystemResource(file);
        if (!resource.exists()) {
            return;
        }
        try {
            environment.getPropertySources().addLast(new ResourcePropertySource("agentrtExternal", resource));
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load external AgentRT config: " + file, e);
        }
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE - 20;
    }
}
