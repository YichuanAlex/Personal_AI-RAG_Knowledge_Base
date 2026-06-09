package com.winning.ihs.agentrt.base.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.*;
import org.springframework.web.client.RestTemplate;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.ProviderConfig;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

/**
    * Embedding 向量服务 — 调用外部 Embedding API 生成文本向量，用于记忆语义搜索
 */
@Service
public class EmbeddingService {

    /** HTTP 请求客户端 — 5秒连接 + 可配置读超时（默认120秒） */
    private final RestTemplate restTemplate = createRestTemplate();

    /** Spring 构造后设置静态实例 */
    public EmbeddingService() { INSTANCE = this; }
    /** 全局静态实例 */
    public static volatile EmbeddingService INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(EmbeddingService.class);

    private static RestTemplate createRestTemplate() {
        int readTimeoutSec = AgentRTProp.INSTANCE.getMemory().getEmbedding().getReadTimeoutSeconds();
        if (readTimeoutSec <= 0) readTimeoutSec = 120;
        var factory = new org.springframework.http.client.SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(readTimeoutSec));
        return new RestTemplate(factory);
    }

    /**
        * 对文本生成 embedding 向量。若 embedding 功能未启用则返回空数组
     */
    public float[] embed(String text) {
        if (!isActive()) {
            return new float[0];
        }
        if (text == null || text.isBlank()) {
            return new float[0];
        }

        String baseUrl = getEmbeddingBaseUrl();
        String apiKey = getEmbeddingApiKey();
        String model = AgentRTProp.INSTANCE.getMemory().getEmbedding().getModel();
        if (model == null || model.isBlank()) {
            log.debug("Embedding skipped: model not configured");
            return new float[0];
        }

        try {
            // 构建请求头
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            // 设置 Authorization 头（apiKey 不为空时）
            if (apiKey != null && !apiKey.isEmpty() && !apiKey.equals("EMPTY")) {
                headers.set("Authorization", "Bearer " + apiKey);
            }

            // 构建请求体
            Map<String, Object> request = Map.of(
                    "model", model,
                    "input", List.of(text)
            );

            // 发送 HTTP 请求并解析响应
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(request, headers);
            ResponseEntity<Map> response = restTemplate.exchange(baseUrl + "/embeddings", HttpMethod.POST, entity, Map.class);

            // 解析响应数据，提取 embedding 向量
            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                Map body = response.getBody();
                List<Map> data = (List<Map>) body.get("data");
                if (data != null && !data.isEmpty()) {
                    Object embeddingObj = data.get(0).get("embedding");
                    if (!(embeddingObj instanceof List<?> rawList) || rawList.isEmpty()) {
                        log.warn("Embedding API returned unexpected response");
                        return new float[0];
                    }
                    float[] result = new float[rawList.size()];
                    for (int i = 0; i < rawList.size(); i++) {
                        Object n = rawList.get(i);
                        result[i] = n instanceof Number num ? num.floatValue() : 0f;
                    }
                    return result;
                }
            }
            log.warn("Embedding API returned unexpected response");
            return new float[0];
        } catch (Exception e) {
            String detail = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            log.warn("Embedding API unavailable, skipping vector generation: {}", detail);
            return new float[0];
        }
    }

    /**
        * 将 float[] 转换为 pgvector 字符串格式：'[0.1,0.2,...]'
     */
    public String toVectorString(float[] embedding) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < embedding.length; i++) {
            if (i > 0) sb.append(",");
            sb.append(embedding[i]);
        }
        sb.append("]");
        return sb.toString();
    }

    /** 记忆总开关 + embedding 子开关均开启时才调用外部 API */
    public boolean isAvailable() {
        return isActive();
    }

    private boolean isActive() {
        var memory = AgentRTProp.INSTANCE.getMemory();
        return memory.isEnabled() && memory.getEmbedding().isEnabled();
    }

    /**
        * 批量嵌入 — 对多条文本同时生成向量
        * 不可用时返回空列表，不阻断写入流程
     */
    public List<float[]> batchEmbed(List<String> texts) {
        if (!isAvailable() || texts == null || texts.isEmpty()) {
            return List.of();
        }
        List<float[]> results = new ArrayList<>();
        for (String text : texts) {
            float[] vec = embed(text);
            results.add(vec);
        }
        return results;
    }

    /** 获取 Embedding API 的 base URL */
    private String getEmbeddingBaseUrl() {
        ProviderConfig embeddingProvider = AgentRTProp.INSTANCE.getProvider().get("embedding-bge");
        if (embeddingProvider != null) {
            String fromConfig = firstOption(embeddingProvider.getOptions(), "baseURL", "base_url", "base-url");
            if (fromConfig != null) {
                return fromConfig;
            }
        }
        return "http://127.0.0.1:11434/v1";
    }

    /** 获取 Embedding API 的 apiKey */
    private String getEmbeddingApiKey() {
        ProviderConfig embeddingProvider = AgentRTProp.INSTANCE.getProvider().get("embedding-bge");
        if (embeddingProvider != null) {
            String fromConfig = firstOption(embeddingProvider.getOptions(), "apiKey", "api_key", "api-key");
            if (fromConfig != null) {
                return fromConfig;
            }
        }
        return "";
    }

    private static String firstOption(Map<String, String> options, String... keys) {
        if (options == null) {
            return null;
        }
        for (String key : keys) {
            String value = options.get(key);
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }
}