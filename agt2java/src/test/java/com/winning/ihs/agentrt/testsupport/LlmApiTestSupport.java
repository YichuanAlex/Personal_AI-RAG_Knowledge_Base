package com.winning.ihs.agentrt.testsupport;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** 需要真实 LLM API 的集成测试：无密钥时跳过而非失败 */
public final class LlmApiTestSupport {

    private LlmApiTestSupport() {
    }

    public static void assumeLlmApiKeyPresent() {
        assumeTrue(hasLlmApiKey(), "缺少 DASHSCOPE_API_KEY/OPENAI_API_KEY，跳过 LLM 连通性测试");
    }

    public static boolean hasLlmApiKey() {
        return isNonBlank(System.getenv("DASHSCOPE_API_KEY"))
                || isNonBlank(System.getenv("OPENAI_API_KEY"));
    }

    private static boolean isNonBlank(String value) {
        return value != null && !value.isBlank();
    }
}
