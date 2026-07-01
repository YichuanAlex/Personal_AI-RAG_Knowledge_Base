package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.spi.RagEmbedder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;

/**
 * Mock Embedder —— 确定性哈希生成稳定向量，用于脱离外部 embedding 服务端到端验证。
 * <p>
 * 算法：SHA-256(text) → 取前 dimension 个字节归一化到 [-1, 1]。
 * 相同文本总是产生相同向量，可复现。
 * </p>
 * <p>
 * 通过 {@code agentrt.rag.embedding.provider=mock} 激活；
 * 真实 BgeEmbedder 为默认（provider=bge）。
 * </p>
 */
public class MockEmbedder implements RagEmbedder {

    private static final Logger log = LoggerFactory.getLogger(MockEmbedder.class);

    private final RagProperties properties;

    public MockEmbedder(RagProperties properties) {
        this.properties = properties;
        log.info("MockEmbedder initialized (deterministic hash vector, dimension={})",
                properties.getEmbedding().getDimension());
    }

    @Override
    public float[] embed(String text) {
        return hashToVector(text);
    }

    @Override
    public List<float[]> embedBatch(List<String> texts) {
        List<float[]> results = new ArrayList<>(texts.size());
        for (String text : texts) {
            results.add(hashToVector(text));
        }
        return results;
    }

    @Override
    public int dimension() {
        return properties.getEmbedding().getDimension();
    }

    @Override
    public String modelId() {
        return "mock-sha256";
    }

    /**
     * SHA-256 确定性向量生成：
     * 1. SHA-256(text) → 32 字节哈希
     * 2. 重复填充直到覆盖 dimension 维
     * 3. 每个字节归一化到 [-1, 1]：((byte & 0xff) / 127.5 - 1.0)
     */
    private float[] hashToVector(String text) {
        int dim = dimension();
        float[] vec = new float[dim];
        byte[] hash = sha256(text);
        for (int i = 0; i < dim; i++) {
            int b = hash[i % hash.length] & 0xFF;
            vec[i] = (b / 127.5f) - 1.0f;
        }
        return vec;
    }

    private static byte[] sha256(String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return md.digest(text.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 not available", e);
        }
    }
}
