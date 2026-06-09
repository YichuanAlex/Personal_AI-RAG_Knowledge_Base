package com.winning.ihs.agentrt.core.provider;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.ProviderConfig;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.reactive.function.client.WebClient;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
    * ChatModel 工厂 — 为不同 Provider 创建 OpenAI 兼容的 ChatModel 实例
    * 支持根据配置创建不同认证方式的 ChatModel
 */
public class ChatModelFactory {

    private static final Logger log = LoggerFactory.getLogger(ChatModelFactory.class);

    public static final ChatModelFactory INSTANCE = new ChatModelFactory();

    private final Map<String, ChatModel> chatModels = new ConcurrentHashMap<>();

    private ChatModelFactory() {}

    public ChatModel getChatModel(String providerId) {
        return chatModels.computeIfAbsent(providerId, this::createChatModel);
    }

    public ChatModel getDefaultChatModel() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        String firstProvider = props.getEnabledProviders().stream()
                .filter(p -> !"embedding-bge".equals(p))
                .findFirst().orElse("wxp-dashscope");
        return getChatModel(firstProvider);
    }

    public String getDefaultModelId() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        String firstProvider = props.getEnabledProviders().stream()
                .filter(p -> !"embedding-bge".equals(p))
                .findFirst().orElse("wxp-dashscope");
        ProviderConfig config = props.getProvider().get(firstProvider);
        if (config != null && !config.getModels().isEmpty()) {
            return config.getModels().values().stream().findFirst()
                    .map(ProviderConfig.ModelConfig::getId).orElse("glm-5.1");
        }
        return "glm-5.1";
    }

    private ChatModel createChatModel(String providerId) {
        AgentRTProp props = AgentRTProp.INSTANCE;
        ProviderConfig config = props.getProvider().get(providerId);
        if (config == null) {
            throw new IllegalArgumentException("Provider not configured: " + providerId);
        }

        Map<String, String> options = config.getOptions();
        String rawBaseURL = firstOption(options, "baseURL", "base_url", "base-url");
        if (rawBaseURL == null || rawBaseURL.isBlank()) {
            rawBaseURL = "https://api.openai.com/v1";
        }
        String apiKey = resolveApiKey(firstOption(options, "apiKey", "api_key", "api-key"), providerId);

        String baseURL;
        String completionsPath;
        try {
            java.net.URI rawUri = new java.net.URI(rawBaseURL);
            String rawPath = rawUri.getRawPath();
            if (rawPath != null && !rawPath.isEmpty() && !rawPath.equals("/")) {
                baseURL = new java.net.URI(rawUri.getScheme(), rawUri.getAuthority(), "/", null, null).toString();
                // 路径已含 /v1 时只追加 /chat/completions，避免 /v1/v1 重复
                if (rawPath.endsWith("/v1")) {
                    completionsPath = rawPath + "/chat/completions";
                } else {
                    completionsPath = rawPath + "/v1/chat/completions";
                }
            } else {
                baseURL = rawBaseURL;
                completionsPath = "/v1/chat/completions";
            }
        } catch (java.net.URISyntaxException e) {
            baseURL = rawBaseURL;
            completionsPath = "/v1/chat/completions";
        }

        String defaultModelId = config.getModels().values().stream()
                .findFirst()
                .map(ProviderConfig.ModelConfig::getId)
                .orElse("gpt-3.5-turbo");

        boolean hasThinkingModel = config.getModels().values().stream()
                .anyMatch(ProviderConfig.ModelConfig::isThinking);

        OpenAiApi api = OpenAiApi.builder()
                .baseUrl(baseURL)
                .apiKey(apiKey)
                .completionsPath(completionsPath)
                .restClientBuilder(createRestClientBuilder())
                .webClientBuilder(createWebClientBuilder(hasThinkingModel))
                .build();

        OpenAiChatOptions chatOptions = OpenAiChatOptions.builder()
                .model(defaultModelId)
                .build();

        OpenAiChatModel chatModel = OpenAiChatModel.builder()
                .openAiApi(api)
                .defaultOptions(chatOptions)
                .build();

        log.info("ChatModel created for {}: baseURL={}, apiKey={}, model={}, thinking={}", providerId, baseURL,
            apiKey != null ? apiKey.substring(0, Math.min(8, apiKey.length())) + "..." : "null", defaultModelId,
            hasThinkingModel);

        ChatModel result = chatModel;
        if (AgentRTProp.INSTANCE.getLogs().getLlm().isChatModel()) {
            result = new LoggingChatModel(chatModel);
            log.info("LoggingChatModel wrapper enabled for {}", providerId);
        }
        return result;
    }

    private String resolveApiKey(String apiKey, String providerId) {
        if (isUsableApiKey(apiKey)) {
            return apiKey;
        }
        String envKey = providerId.toUpperCase().replace("-", "_") + "_API_KEY";
        String envValue = System.getenv(envKey);
        if (isUsableApiKey(envValue)) {
            return envValue;
        }
        String globalKey = System.getenv("DASHSCOPE_API_KEY");
        if (isUsableApiKey(globalKey)) {
            return globalKey;
        }
        globalKey = System.getenv("OPENAI_API_KEY");
        if (isUsableApiKey(globalKey)) {
            return globalKey;
        }
        log.warn("No API key found for provider {} (configure DASHSCOPE_API_KEY or agentrt.provider.{}.options.api-key)",
                providerId, providerId);
        return apiKey != null ? apiKey : "";
    }

    static boolean isUsableApiKey(String apiKey) {
        if (apiKey == null || apiKey.isBlank()) {
            return false;
        }
        if (apiKey.equals("EMPTY") || apiKey.startsWith("sk-placeholder") || apiKey.startsWith("sk-agentrt-unconfigured")) {
            return false;
        }
        // classpath 占位符未解析时不应作为 Bearer token 发出
        return !apiKey.startsWith("${") || !apiKey.contains("}");
    }

    public void clearCache() {
        chatModels.clear();
    }

    private RestClient.Builder createRestClientBuilder() {
        int fetchTimeoutMs = AgentRTProp.INSTANCE.getStability().getFetchTimeout();
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(fetchTimeoutMs));
        requestFactory.setReadTimeout(Duration.ofMillis(fetchTimeoutMs));
        RestClient.Builder builder = RestClient.builder().requestFactory(requestFactory);
        if (AgentRTProp.INSTANCE.getLogs().getLlm().isHttp()) {
            builder.requestInterceptor(new LoggingInterceptor());
            log.info("LlmHttpLoggingInterceptor enabled for RestClient");
        }
        return builder;
    }

    private WebClient.Builder createWebClientBuilder(boolean enableThinking) {
        WebClient.Builder builder = WebClient.builder();
        boolean logHttp = AgentRTProp.INSTANCE.getLogs().getLlm().isHttp();
        // EnableThinkingFilter 内部已集成 HTTP 日志功能（记录原始请求 JSON）
        // 无论 enableThinking 是否为 true，只要 logHttp 开启就需要注入 filter
        if (enableThinking || logHttp) {
            builder.filter(new EnableThinkingFilter(logHttp, enableThinking));
            log.info("EnableThinkingFilter added to WebClient (thinking={}, logHttp={})", enableThinking, logHttp);
        }
        return builder;
    }

    public Map<String, ChatModel> getChatModels() {
        return chatModels;
    }

    private static String firstOption(Map<String, String> options, String... keys) {
        if (options == null) {
            return "";
        }
        for (String key : keys) {
            String value = options.get(key);
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }
}