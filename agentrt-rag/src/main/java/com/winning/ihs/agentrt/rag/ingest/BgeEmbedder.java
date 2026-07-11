package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.spi.RagEmbedder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * BGE Embedder —— 延迟创建 EmbeddingModel，支持前端运行时保存 API Key 后即刻生效。
 * <p>
 * 启动时不读 Key，首次 embed/embedBatch 调用时从 RagProperties 读取；
 * 若 Key 为空则抛出 IllegalStateException（上层 IngestionPipeline 捕获后降级 BM25）。
 * </p>
 */
public class BgeEmbedder implements RagEmbedder {

    private static final Logger log = LoggerFactory.getLogger(BgeEmbedder.class);

    private final RagProperties properties;
    private volatile Object delegate; // EmbeddingModel or null
    private volatile String lastKey;

    public BgeEmbedder(RagProperties properties) {
        this.properties = properties;
    }

    /** 使用 Spring AI 自动装配的 EmbeddingModel 直接委托。 */
    public BgeEmbedder(org.springframework.ai.embedding.EmbeddingModel delegate, RagProperties properties) {
        this.properties = properties;
        this.delegate = delegate;
    }

    private org.springframework.ai.embedding.EmbeddingModel ensureDelegate() {
        // 如果已通过构造器注入（两参构造器），直接返回
        if (delegate != null) {
            return (org.springframework.ai.embedding.EmbeddingModel) delegate;
        }
        var e = properties.getEmbedding();
        var key = e.getApiKey();
        if (key == null || key.isBlank()) {
            return null;
        }
        if (key.equals(lastKey) && delegate != null) {
            return (org.springframework.ai.embedding.EmbeddingModel) delegate;
        }
        synchronized (this) {
            if (delegate != null)
                return (org.springframework.ai.embedding.EmbeddingModel) delegate;
            log.info("BgeEmbedder: creating real model (baseUrl={}, model={})",
                    e.getBaseUrl(), e.getModel());
            var baseUrl = e.getBaseUrl();
            // Spring AI OpenAiApi 内部追加 /v1/embeddings，baseUrl 不能带 /v1 后缀
            if (baseUrl.endsWith("/v1")) baseUrl = baseUrl.substring(0, baseUrl.length() - 3);
            if (baseUrl.endsWith("/")) baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
            var api = org.springframework.ai.openai.api.OpenAiApi.builder()
                    .baseUrl(baseUrl)
                    .apiKey(key)
                    .build();
            var model = new org.springframework.ai.openai.OpenAiEmbeddingModel(api,
                    org.springframework.ai.document.MetadataMode.EMBED,
                    org.springframework.ai.openai.OpenAiEmbeddingOptions.builder()
                            .model(e.getModel())
                            .build());
            delegate = model;
            lastKey = key;
            return model;
        }
    }

    @Override
    public float[] embed(String text) {
        var m = ensureDelegate();
        if (m == null) throw new IllegalStateException("Embedding API key not configured");
        return m.embed(text);
    }

    @Override
    public List<float[]> embedBatch(List<String> texts) {
        var m = ensureDelegate();
        if (m == null) throw new IllegalStateException("Embedding API key not configured");
        int batchSize = properties.getEmbedding().getBatchSize();
        if (batchSize <= 0 || texts.size() <= batchSize) {
            return m.embed(texts);
        }
        List<float[]> all = new ArrayList<>(texts.size());
        for (int i = 0; i < texts.size(); i += batchSize) {
            int end = Math.min(i + batchSize, texts.size());
            List<String> batch = texts.subList(i, end);
            all.addAll(m.embed(batch));
        }
        return all;
    }

    @Override
    public int dimension() {
        return properties.getEmbedding().getDimension();
    }

    @Override
    public String modelId() {
        return properties.getEmbedding().getModel();
    }
}
