package com.winning.ihs.agentrt.rag.spi;

import java.util.List;

/**
 * 向量化 Provider —— 包装 Spring AI EmbeddingModel，对外暴露窄接口。
 */
public interface RagEmbedder {

    /** 单文本向量化。 */
    float[] embed(String text);

    /** 批量向量化（必须真批量，一次 HTTP 多条 input）。 */
    List<float[]> embedBatch(List<String> texts);

    /** embedding 向量维度。 */
    int dimension();

    /** 当前模型标识。 */
    String modelId();
}
