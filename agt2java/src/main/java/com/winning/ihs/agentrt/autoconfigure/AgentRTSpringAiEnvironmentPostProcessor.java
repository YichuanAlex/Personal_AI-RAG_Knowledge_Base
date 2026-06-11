package com.winning.ihs.agentrt.autoconfigure;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 将 {@code agentrt.mcp-server.*} 桥接到 Spring AI 所需的 {@code spring.ai.mcp.server.*} 键，
 * 使宿主无需配置 {@code spring.ai.mcp.server}。
 * <p>
 * 同时为 Spring AI 自动配置的 OpenAI 系列 Bean 提供 apiKey 兜底（从 provider 配置中读取），
 * 避免未显式排除自动配置时因缺少 apiKey 而报错。
 */
public class AgentRTSpringAiEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    static final String BRIDGE_SOURCE = "agentrtSpringAiBridge";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        System.err.println("[AgentRT-SpringAI-Bridge] postProcessEnvironment invoked");
        Map<String, Object> bridge = new LinkedHashMap<>();

        // MCP Server 桥接
        copyIfSet(environment, bridge, "agentrt.mcp-server.enabled", "spring.ai.mcp.server.enabled");
        copyIfSet(environment, bridge, "agentrt.mcp-server.protocol", "spring.ai.mcp.server.protocol");
        copyIfSet(environment, bridge, "agentrt.mcp-server.name", "spring.ai.mcp.server.name");
        copyIfSet(environment, bridge, "agentrt.mcp-server.version", "spring.ai.mcp.server.version");
        copyIfSet(environment, bridge, "agentrt.mcp-server.type", "spring.ai.mcp.server.type");
        copyIfSet(environment, bridge, "agentrt.mcp-server.annotation-scanner.enabled",
                "spring.ai.mcp.server.annotation-scanner.enabled");
        copyIfSet(environment, bridge, "agentrt.mcp-server.streamable-http.mcp-endpoint",
                "spring.ai.mcp.server.streamable-http.mcp-endpoint");

        // OpenAI apiKey 兜底 — 从 provider 配置中解析，供 Spring AI 自动配置 Bean 使用
        bridgeOpenAiApiKey(environment, bridge);

        if (bridge.isEmpty()) {
            System.err.println("[AgentRT-SpringAI-Bridge] bridge is EMPTY, skipping");
            return;
        }
        if (environment.getPropertySources().contains(BRIDGE_SOURCE)) {
            System.err.println("[AgentRT-SpringAI-Bridge] already registered, skipping");
            return;
        }
        System.err.println("[AgentRT-SpringAI-Bridge] registering bridge: " + bridge.keySet());
        environment.getPropertySources().addFirst(new MapPropertySource(BRIDGE_SOURCE, bridge));
    }

    private static void bridgeOpenAiApiKey(ConfigurableEnvironment env, Map<String, Object> target) {
        String providerKey = resolveProviderApiKey(env);
        System.err.println("[AgentRT-SpringAI-Bridge] resolveProviderApiKey=" + providerKey);
        String apiKey = firstUsableKey(
                providerKey,
                System.getenv("DASHSCOPE_API_KEY"),
                System.getenv("OPENAI_API_KEY"));
        if (apiKey == null) {
            apiKey = "sk-agentrt-unconfigured";
        }
        System.err.println("[AgentRT-SpringAI-Bridge] resolved apiKey=" + apiKey.substring(0, Math.min(8, apiKey.length())) + "...");
        target.put("spring.ai.openai.api-key", apiKey);
        target.put("spring.ai.openai.audio.speech.api-key", apiKey);
        target.put("spring.ai.openai.audio.transcription.api-key", apiKey);
        target.put("spring.ai.openai.embedding.api-key", apiKey);
        target.put("spring.ai.openai.image.api-key", apiKey);
        target.put("spring.ai.openai.moderation.api-key", apiKey);
    }

    /**
     * 遍历所有 agentrt.provider.*.options.apiKey，返回第一个有效值。
     * 跳过嵌入模型专用 Provider（embedding-bge）和 apiKey=EMPTY 的条目。
     */
    private static String resolveProviderApiKey(ConfigurableEnvironment env) {
        // 已知 provider id 列表；新增 provider 时此处无需改动（fallback 到 env var）
        String[] knownProviders = {"wxp-dashscope", "wxp-copilot"};
        for (String pid : knownProviders) {
            String key = env.getProperty("agentrt.provider." + pid + ".options.apiKey");
            if (key != null && !key.isBlank() && !key.equals("EMPTY")
                    && !(key.startsWith("${") && key.contains("}"))) {
                return key;
            }
        }
        return null;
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
        return Ordered.LOWEST_PRECEDENCE;
    }
}
