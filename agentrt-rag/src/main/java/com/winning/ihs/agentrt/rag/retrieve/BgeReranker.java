package com.winning.ihs.agentrt.rag.retrieve;

import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.spi.RagReranker;
import com.winning.ihs.agentrt.rag.spi.ScoredRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.*;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.util.*;

/**
 * BGE Reranker 实现 —— 调用硅基流动 /v1/rerank API（cross-encoder 精排）。
 * <p>
 * 与 BgeEmbedder 同用 SiliconFlow OpenAI 兼容 API，通过 agentrt.rag.rerank 配置切换。
 * </p>
 */
public class BgeReranker implements RagReranker {

    private static final Logger log = LoggerFactory.getLogger(BgeReranker.class);

    private final RestTemplate restTemplate;
    private final RagProperties properties;
    private final String baseUrl;

    public BgeReranker(RagProperties properties) {
        this.properties = properties;
        String rerankBase = properties.getRerank().getBaseUrl();
        if (rerankBase != null && !rerankBase.isEmpty()) {
            this.baseUrl = rerankBase.replaceAll("/v1$", "");
        } else {
            this.baseUrl = properties.getEmbedding().getBaseUrl().replaceAll("/v1$", "");
        }
        var factory = new org.springframework.http.client.SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(30));
        this.restTemplate = new RestTemplate(factory);
    }

    @Override
    public List<ScoredRecord> rerank(String query, List<ScoredRecord> candidates, int topN) {
        if (candidates.isEmpty()) return candidates;

        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("Authorization", "Bearer " + resolveApiKey());

            // 提取文档内容列表
            List<String> documents = candidates.stream()
                    .map(ScoredRecord::content)
                    .map(c -> c.length() > 1500 ? c.substring(0, 1500) : c)
                    .toList();

            String model = properties.getRerank().getProvider();
            if (model == null || model.equals("bge-reranker")) {
                model = "BAAI/bge-reranker-v2-m3";
            }

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", model);
            body.put("query", query);
            body.put("documents", documents);
            body.put("top_n", topN > 0 ? topN : properties.getRerank().getTopN());
            body.put("return_documents", false);

            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);
            @SuppressWarnings("rawtypes")
            ResponseEntity<Map> resp = restTemplate.exchange(
                    baseUrl + "/v1/rerank", HttpMethod.POST, entity, Map.class);

            if (resp.getStatusCode().is2xxSuccessful() && resp.getBody() != null) {
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> results = (List<Map<String, Object>>) resp.getBody().get("results");
                if (results != null) {
                    List<ScoredRecord> reranked = new ArrayList<>(results.size());
                    for (Map<String, Object> r : results) {
                        int idx = ((Number) r.get("index")).intValue();
                        double score = ((Number) r.get("relevance_score")).doubleValue();
                        ScoredRecord orig = candidates.get(idx);
                        reranked.add(new ScoredRecord(
                                orig.id(), orig.docId(), orig.content(),
                                score, orig.metadata(), orig.sourceUri()
                        ));
                    }
                    log.debug("Reranker: {} candidates → {} reranked (model={})",
                            candidates.size(), reranked.size(), model);
                    return reranked;
                }
            }
            log.warn("Reranker API returned unexpected response, fallback to original order");
        } catch (Exception e) {
            log.warn("Reranker unavailable ({}), fallback to original order: {}", e.getClass().getSimpleName(), e.getMessage());
        }

        // 降级：截断返回
        if (candidates.size() <= topN) return new ArrayList<>(candidates);
        return new ArrayList<>(candidates.subList(0, topN));
    }

    /** 解析 API Key：优先 Rerank 配置，回退 Embedding 配置。 */
    private String resolveApiKey() {
        String key = properties.getRerank().getApiKey();
        if (key != null && !key.isEmpty()) return key;
        key = properties.getEmbedding().getApiKey();
        if (key != null && !key.isEmpty()) return key;
        return "EMPTY";
    }
}
