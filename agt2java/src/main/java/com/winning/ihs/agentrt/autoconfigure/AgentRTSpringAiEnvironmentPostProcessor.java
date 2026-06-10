package com.winning.ihs.agentrt.autoconfigure;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 将 {@code agentrt.llm.openai.*} / {@code agentrt.mcp-server.*} 桥接到 Spring AI 所需的 {@code spring.ai.*} 键，
 * 使宿主无需配置 {@code spring.ai.openai} / {@code spring.ai.mcp.server}。
 */
public class AgentRTSpringAiEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    static final String BRIDGE_SOURCE = "agentrtSpringAiBridge";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        Map<String, Object> bridge = new LinkedHashMap<>();
        copyIfSet(environment, bridge, "agentrt.llm.openai.base-url", "spring.ai.openai.base-url");
        bridgeOpenAiApiKey(environment, bridge);
        copyIfSet(environment, bridge, "agentrt.llm.openai.chat.options.model", "spring.ai.openai.chat.options.model");

        copyIfSet(environment, bridge, "agentrt.mcp-server.enabled", "spring.ai.mcp.server.enabled");
        copyIfSet(environment, bridge, "agentrt.mcp-server.protocol", "spring.ai.mcp.server.protocol");
        copyIfSet(environment, bridge, "agentrt.mcp-server.name", "spring.ai.mcp.server.name");
        copyIfSet(environment, bridge, "agentrt.mcp-server.version", "spring.ai.mcp.server.version");
        copyIfSet(environment, bridge, "agentrt.mcp-server.type", "spring.ai.mcp.server.type");
        copyIfSet(environment, bridge, "agentrt.mcp-server.annotation-scanner.enabled",
                "spring.ai.mcp.server.annotation-scanner.enabled");
        copyIfSet(environment, bridge, "agentrt.mcp-server.streamable-http.mcp-endpoint",
                "spring.ai.mcp.server.streamable-http.mcp-endpoint");

        if (bridge.isEmpty()) {
            return;
        }
        if (environment.getPropertySources().contains(BRIDGE_SOURCE)) {
            return;
        }
        environment.getPropertySources().addFirst(new MapPropertySource(BRIDGE_SOURCE, bridge));
    }

    private static void bridgeOpenAiApiKey(ConfigurableEnvironment env, Map<String, Object> target) {
        String apiKey = firstUsableKey(
                env.getProperty("agentrt.llm.openai.api-key"),
                System.getenv("DASHSCOPE_API_KEY"),
                System.getenv("OPENAI_API_KEY"));
        if (apiKey == null) {
            apiKey = "sk-agentrt-unconfigured";
        }
        target.put("spring.ai.openai.api-key", apiKey);
        target.put("spring.ai.openai.speech.api-key", apiKey);
        target.put("spring.ai.openai.transcription.api-key", apiKey);
        target.put("spring.ai.openai.embedding.api-key", apiKey);
        target.put("spring.ai.openai.image.api-key", apiKey);
    }

    private static String firstUsableKey(String... candidates) {
        for (String candidate : candidates) {
            if (candidate == null || candidate.isBlank()) {
                continue;
            }
            if (candidate.startsWith("${") && candidate.contains("}")) {
                continue;
            }
            return candidate;
        }
        return null;
    }

    private static void copyIfSet(ConfigurableEnvironment env, Map<String, Object> target,
                                  String agentrtKey, String springKey) {
        if (env.containsProperty(agentrtKey)) {
            String value = env.getProperty(agentrtKey);
            if (value != null && !value.isBlank()) {
                target.put(springKey, value);
            }
        }
    }

    @Override
    public int getOrder() {
        // 在 ConfigDataEnvironmentPostProcessor 及 spring.config.import 之后桥接，确保 agentrt.* 已解析
        return Ordered.LOWEST_PRECEDENCE;
    }
}
