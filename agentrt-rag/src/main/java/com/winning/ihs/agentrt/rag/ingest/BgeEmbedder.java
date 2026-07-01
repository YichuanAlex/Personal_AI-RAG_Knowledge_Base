package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.spi.RagEmbedder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;

import java.util.List;

/**
 * BGE Embedder 实现 —— 包装 Spring AI EmbeddingModel，对外暴露窄接口。
 * 必须真批量（一次 HTTP 多条 input），修正现有 EmbeddingService 的逐条串行缺陷。
 */
public class BgeEmbedder implements RagEmbedder {

    private static final Logger log = LoggerFactory.getLogger(BgeEmbedder.class);

    private final EmbeddingModel embeddingModel;
    private final RagProperties properties;

    public BgeEmbedder(EmbeddingModel embeddingModel, RagProperties properties) {
        this.embeddingModel = embeddingModel;
        this.properties = properties;
    }

    @Override
    public float[] embed(String text) {
        return embeddingModel.embed(text);
    }

    @Override
    public List<float[]> embedBatch(List<String> texts) {
        // Spring AI EmbeddingModel.embed(List<String>) 内部做真批量（一次 HTTP）
        return embeddingModel.embed(texts);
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
