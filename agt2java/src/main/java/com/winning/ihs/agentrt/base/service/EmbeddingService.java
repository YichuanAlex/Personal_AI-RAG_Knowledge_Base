package com.winning.ihs.agentrt.base.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.*;
import org.springframework.web.client.RestTemplate;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.ProviderConfig;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

/**
 * Embedding 向量服务 — 调用外部 Embedding API 生成文本向量，用于记忆语义搜索。
 */
@Service
public class EmbeddingService {

    /** Spring 构造后设置静态实例 */
    public EmbeddingService() { INSTANCE = this; }
    /** 全局静态实例 */
    public static volatile EmbeddingService INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(EmbeddingService.class);

    /** HTTP 请求客户端 */
    private final RestTemplate restTemplate = new RestTemplate();

    /**
     * 对文本生成 embedding 向量。若 embedding 功能未启用则返回空数组。
     */
    public float[] embed(String text) {
        if (!AgentRTProp.INSTANCE.getMemory().getEmbedding().isEnabled()) { // embedding 未启用则直接返回
            return new float[0];
        }

        String baseUrl = getEmbeddingBaseUrl();
        String apiKey = getEmbeddingApiKey();
        String model = AgentRTProp.INSTANCE.getMemory().getEmbedding().getModel();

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
                    List<Double> embeddingList = (List<Double>) data.get(0).get("embedding");
                    float[] result = new float[embeddingList.size()];
                    for (int i = 0; i < embeddingList.size(); i++) {
                        result[i] = embeddingList.get(i).floatValue();
                    }
                    return result;
                }
            }
            log.warn("Embedding API returned unexpected response");
            return new float[0];
        } catch (Exception e) {
            log.error("Embedding API error: {}", e.getMessage());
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

    /** 获取 Embedding API 的 base URL */
    private String getEmbeddingBaseUrl() {
        ProviderConfig embeddingProvider = AgentRTProp.INSTANCE.getProvider().get("embedding-bge");
        if (embeddingProvider != null && embeddingProvider.getOptions().containsKey("baseURL")) {
            return embeddingProvider.getOptions().get("baseURL");
        }
        return "http://localhost:28033/v1";
    }

    /** 获取 Embedding API 的 apiKey */
    private String getEmbeddingApiKey() {
        ProviderConfig embeddingProvider = AgentRTProp.INSTANCE.getProvider().get("embedding-bge");
        if (embeddingProvider != null && embeddingProvider.getOptions().containsKey("apiKey")) {
            return embeddingProvider.getOptions().get("apiKey");
        }
        return "";
    }

}