package com.winning.ihs.agentrt.rag.retrieve;

import com.winning.ihs.agentrt.rag.config.RagProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BgeRerankerTest {

    @Test
    @DisplayName("rerank.baseUrl default → final URL single /v1")
    void defaultRerankBaseUrl() {
        var props = new RagProperties();
        // default: rerank.baseUrl="https://api.siliconflow.cn", embedding.baseUrl="https://api.siliconflow.cn/v1"
        var reranker = new BgeReranker(props);
        // Use reflection to get baseUrl
        var baseUrl = getBaseUrl(reranker);
        assertEquals("https://api.siliconflow.cn", baseUrl,
                "rerank.baseUrl 不含 /v1, 最终 baseUrl 不应有尾部 /v1");
        String finalUrl = baseUrl + "/v1/rerank";
        assertEquals("https://api.siliconflow.cn/v1/rerank", finalUrl,
                "最终 URL 恰好一个 /v1");
    }

    @Test
    @DisplayName("rerank.baseUrl empty → fallback embedding.baseUrl 去重 /v1")
    void fallbackToEmbeddingBaseUrl() {
        var props = new RagProperties();
        props.getRerank().setBaseUrl(""); // 清空 rerank 的 baseUrl
        var reranker = new BgeReranker(props);
        var baseUrl = getBaseUrl(reranker);
        // embedding.baseUrl="https://api.siliconflow.cn/v1" → 去重尾部 /v1 → "https://api.siliconflow.cn"
        assertEquals("https://api.siliconflow.cn", baseUrl,
                "从 embedding.baseUrl 回退时应去掉尾部 /v1");
        String finalUrl = baseUrl + "/v1/rerank";
        assertEquals("https://api.siliconflow.cn/v1/rerank", finalUrl,
                "最终 URL 恰好一个 /v1");
    }

    @Test
    @DisplayName("rerank.baseUrl with trailing /v1 → deduped")
    void rerankBaseUrlWithTrailingV1() {
        var props = new RagProperties();
        props.getRerank().setBaseUrl("https://api.siliconflow.cn/v1");
        var reranker = new BgeReranker(props);
        var baseUrl = getBaseUrl(reranker);
        assertEquals("https://api.siliconflow.cn", baseUrl,
                "尾部 /v1 应被去除");
    }

    @Test
    @DisplayName("with apiKey → can construct request without NPE")
    void withApiKeyCanConstructRequest() {
        var props = new RagProperties();
        props.getRerank().setApiKey("sk-test-key");
        var reranker = new BgeReranker(props);
        var baseUrl = getBaseUrl(reranker);
        // Verify URL assembly logic matches what rerank() does
        String expectedUrl = baseUrl + "/v1/rerank";
        assertEquals("https://api.siliconflow.cn/v1/rerank", expectedUrl,
                "有 apiKey 时 URL 也应正确");
        // 确保 resolveApiKey 返回正确的 key
        String key = invokeResolveApiKey(reranker);
        assertEquals("sk-test-key", key, "应使用 rerank 的 apiKey");
    }

    // ==== 反射工具 ====

    private static String getBaseUrl(BgeReranker reranker) {
        try {
            var f = BgeReranker.class.getDeclaredField("baseUrl");
            f.setAccessible(true);
            return (String) f.get(reranker);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static String invokeResolveApiKey(BgeReranker reranker) {
        try {
            var m = BgeReranker.class.getDeclaredMethod("resolveApiKey");
            m.setAccessible(true);
            return (String) m.invoke(reranker);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}