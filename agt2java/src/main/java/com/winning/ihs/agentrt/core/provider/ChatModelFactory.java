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
import org.springframework.http.client.reactive.JdkClientHttpConnector;
import org.springframework.web.client.RestClient;
import org.springframework.web.reactive.function.client.WebClient;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ChatModel 工厂 — 为不同 Provider 创建 OpenAI 兼容的 ChatModel 实例。
 * 支持根据配置创建不同认证方式的 ChatModel。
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

        String rawBaseURL = config.getOptions().getOrDefault("baseURL", "https://api.openai.com/v1");
        String apiKey = resolveApiKey(config.getOptions().getOrDefault("apiKey", ""), providerId);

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

        OpenAiChatOptions options = OpenAiChatOptions.builder()
                .model(defaultModelId)
                .build();

        OpenAiChatModel chatModel = OpenAiChatModel.builder()
                .openAiApi(api)
                .defaultOptions(options)
                .build();

        log.info("ChatModel created for {}: baseURL={}, apiKey={}, model={}, thinking={}, incrementalToolArgs={}",
            providerId, baseURL,
            apiKey != null ? apiKey.substring(0, Math.min(8, apiKey.length())) + "..." : "null", defaultModelId,
            hasThinkingModel, AgentRTProp.INSTANCE.getStability().isIncrementalToolArgs());

        return AgentRTProp.INSTANCE.getStability().isIncrementalToolArgs()
                ? new IncrementalToolArgsChatModel(chatModel)
                : chatModel;
    }

    private String resolveApiKey(String apiKey, String providerId) {
        if (apiKey != null && !apiKey.isEmpty() && !apiKey.startsWith("sk-placeholder") && !apiKey.equals("EMPTY")) {
            return apiKey;
        }
        String envKey = providerId.toUpperCase().replace("-", "_") + "_API_KEY";
        String envValue = System.getenv(envKey);
        if (envValue != null && !envValue.isEmpty()) {
            return envValue;
        }
        String globalKey = System.getenv("DASHSCOPE_API_KEY");
        if (globalKey != null && !globalKey.isEmpty()) {
            return globalKey;
        }
        log.warn("No API key found for provider {}, using placeholder", providerId);
        return apiKey;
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
        if (AgentRTProp.INSTANCE.getLogs().getLlm().isHttplog()) {
            builder.requestInterceptor(new LoggingInterceptor());
            log.info("LlmHttpLoggingInterceptor enabled for RestClient");
        }
        return builder;
    }

    private WebClient.Builder createWebClientBuilder(boolean enableThinking) {
        WebClient.Builder builder = WebClient.builder();

        // 流式调用超时：默认 WebClient 不设响应超时，曾导致挂起的 /chat/completions 流式请求
        // 长时间（实测可达 1 小时）占死线程。底层为 JDK HttpClient（无 reactor-netty），
        // 故用 JdkClientHttpConnector.setReadTimeout 施加「流式 chunk 间隔超时」
        // （Flux.timeout 语义：两次数据信号之间超过该时长即失败），对应 stability.streamChunkTimeout。
        int chunkTimeoutMs = AgentRTProp.INSTANCE.getStability().getStreamChunkTimeout();
        int connectTimeoutMs = AgentRTProp.INSTANCE.getStability().getWebFetchConnectTimeout();
        java.net.http.HttpClient jdkHttpClient = java.net.http.HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(connectTimeoutMs))
                .build();
        JdkClientHttpConnector connector = new JdkClientHttpConnector(jdkHttpClient);
        connector.setReadTimeout(Duration.ofMillis(chunkTimeoutMs));
        builder.clientConnector(connector);
        log.info("WebClient stream timeout configured: connectTimeout={}ms, chunkReadTimeout={}ms",
                connectTimeoutMs, chunkTimeoutMs);

        boolean logHttp = AgentRTProp.INSTANCE.getLogs().getLlm().isHttplog();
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
}