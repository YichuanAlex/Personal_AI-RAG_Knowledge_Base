package com.winning.ihs.agentrt.chat.compact;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("ErrorClassifier 测试")
class ErrorClassifierTest {

    @Nested
    @DisplayName("PTL 关键词识别 — 英文")
    class PtlEnglishKeywords {

        @Test
        @DisplayName("识别 prompt is too long")
        void promptIsTooLong() {
            assertThat(ErrorClassifier.classify("prompt is too long: 2048 tokens max"))
                    .isEqualTo(ErrorClassification.PTL);
        }

        @Test
        @DisplayName("识别 context length exceeded")
        void contextLengthExceeded() {
            assertThat(ErrorClassifier.classify("This model's context length exceeded limit of 4096"))
                    .isEqualTo(ErrorClassification.PTL);
        }

        @Test
        @DisplayName("识别 maximum context length")
        void maximumContextLength() {
            assertThat(ErrorClassifier.classify("This model's maximum context length is 8192 tokens"))
                    .isEqualTo(ErrorClassification.PTL);
        }

        @Test
        @DisplayName("识别 too many tokens")
        void tooManyTokens() {
            assertThat(ErrorClassifier.classify("too many tokens in the request"))
                    .isEqualTo(ErrorClassification.PTL);
        }

        @Test
        @DisplayName("识别 input is too long")
        void inputTooLong() {
            assertThat(ErrorClassifier.classify("input is too long for this model"))
                    .isEqualTo(ErrorClassification.PTL);
        }

        @Test
        @DisplayName("识别 token limit exceeded")
        void tokenLimitExceeded() {
            assertThat(ErrorClassifier.classify("token limit exceeded: input exceeds model capacity"))
                    .isEqualTo(ErrorClassification.PTL);
        }

        @Test
        @DisplayName("大小写混合也能识别")
        void mixedCase() {
            assertThat(ErrorClassifier.classify("PROMPT IS TOO LONG FOR THIS MODEL"))
                    .isEqualTo(ErrorClassification.PTL);
            assertThat(ErrorClassifier.classify("Context Length Exceeded"))
                    .isEqualTo(ErrorClassification.PTL);
        }
    }

    @Nested
    @DisplayName("PTL 关键词识别 — 中文")
    class PtlChineseKeywords {

        @Test
        @DisplayName("识别 超出上下文长度")
        void exceedContextLengthChinese() {
            assertThat(ErrorClassifier.classify("请求超出上下文长度限制"))
                    .isEqualTo(ErrorClassification.PTL);
        }

        @Test
        @DisplayName("识别 输入过长")
        void inputTooLongChinese() {
            assertThat(ErrorClassifier.classify("输入过长，请减少输入内容"))
                    .isEqualTo(ErrorClassification.PTL);
        }

        @Test
        @DisplayName("识别 token 数超限")
        void tokenLimitChinese() {
            assertThat(ErrorClassifier.classify("token 数超限，请缩短输入"))
                    .isEqualTo(ErrorClassification.PTL);
        }

        @Test
        @DisplayName("识别 输入长度 (DashScope)")
        void inputLengthChinese() {
            assertThat(ErrorClassifier.classify("输入长度超过模型限制"))
                    .isEqualTo(ErrorClassification.PTL);
        }

        @Test
        @DisplayName("识别 超出模型上下文 (DashScope)")
        void exceedModelContext() {
            assertThat(ErrorClassifier.classify("请求内容超出模型上下文限制"))
                    .isEqualTo(ErrorClassification.PTL);
        }
    }

    @Nested
    @DisplayName("PTL 关键词识别 — DashScope / 通义千问")
    class PtlDashScopeKeywords {

        @Test
        @DisplayName("识别 range of input length")
        void rangeOfInputLength() {
            assertThat(ErrorClassifier.classify("Range of input length should be [1, 128000]"))
                    .isEqualTo(ErrorClassification.PTL);
        }

        @Test
        @DisplayName("识别 input length should be")
        void inputLengthShouldBe() {
            assertThat(ErrorClassifier.classify("The input length should be within the limit"))
                    .isEqualTo(ErrorClassification.PTL);
        }

        @Test
        @DisplayName("识别 input_too_long 错误码")
        void inputTooLongCode() {
            assertThat(ErrorClassifier.classify("Error code: input_too_long"))
                    .isEqualTo(ErrorClassification.PTL);
        }
    }

    @Nested
    @DisplayName("PTL 特殊规则 — 400 Bad Request")
    class Ptl400Rule {

        @Test
        @DisplayName("400 Bad Request 含 token 关键词 → PTL")
        void badRequestWithToken() {
            assertThat(ErrorClassifier.classify("400 bad request: token count exceeds limit"))
                    .isEqualTo(ErrorClassification.PTL);
        }

        @Test
        @DisplayName("400 Bad Request 含 context 关键词 → PTL")
        void badRequestWithContext() {
            assertThat(ErrorClassifier.classify("400 bad request: context window exceeded"))
                    .isEqualTo(ErrorClassification.PTL);
        }

        @Test
        @DisplayName("400 Bad Request 无 token/context 关键词 → UNKNOWN")
        void badRequestWithoutKeyword() {
            assertThat(ErrorClassifier.classify("400 bad request: invalid parameter"))
                    .isEqualTo(ErrorClassification.UNKNOWN);
        }

        @Test
        @DisplayName("400 Bad Request 含 length 关键词 → PTL (DashScope)")
        void badRequestWithLength() {
            assertThat(ErrorClassifier.classify("400 bad request: Range of input length should be [1, 128000]"))
                    .isEqualTo(ErrorClassification.PTL);
        }

        @Test
        @DisplayName("400 Bad Request 含 长度 关键词 → PTL (DashScope 中文)")
        void badRequestWithLengthChinese() {
            assertThat(ErrorClassifier.classify("400 bad request: 输入长度超出限制"))
                    .isEqualTo(ErrorClassification.PTL);
        }

        @Test
        @DisplayName("400 Bad Request 含 exceed 关键词 → PTL")
        void badRequestWithExceed() {
            assertThat(ErrorClassifier.classify("400 bad request: request size exceed limit"))
                    .isEqualTo(ErrorClassification.PTL);
        }
    }

    @Nested
    @DisplayName("RATE_LIMIT 分类")
    class RateLimitTests {

        @Test
        @DisplayName("识别 rate limit")
        void rateLimitError() {
            assertThat(ErrorClassifier.classify("rate limit exceeded: too many requests"))
                    .isEqualTo(ErrorClassification.RATE_LIMIT);
        }

        @Test
        @DisplayName("识别 too many requests")
        void tooManyRequests() {
            assertThat(ErrorClassifier.classify("too many requests from this IP"))
                    .isEqualTo(ErrorClassification.RATE_LIMIT);
        }

        @Test
        @DisplayName("识别 429 状态码")
        void rateLimit429() {
            assertThat(ErrorClassifier.classify("HTTP 429: Too Many Requests"))
                    .isEqualTo(ErrorClassification.RATE_LIMIT);
        }

        @Test
        @DisplayName("识别中文 请求频率过高")
        void rateLimitChinese() {
            assertThat(ErrorClassifier.classify("请求频率过高，请稍后重试"))
                    .isEqualTo(ErrorClassification.RATE_LIMIT);
        }
    }

    @Nested
    @DisplayName("SERVER_ERROR 分类")
    class ServerErrorTests {

        @Test
        @DisplayName("识别 500 状态码")
        void serverError500() {
            assertThat(ErrorClassifier.classify("HTTP 500: Internal Server Error"))
                    .isEqualTo(ErrorClassification.SERVER_ERROR);
        }

        @Test
        @DisplayName("识别 internal server error")
        void internalServerError() {
            assertThat(ErrorClassifier.classify("internal server error"))
                    .isEqualTo(ErrorClassification.SERVER_ERROR);
        }

        @Test
        @DisplayName("识别 server error")
        void serverError() {
            assertThat(ErrorClassifier.classify("server error occurred"))
                    .isEqualTo(ErrorClassification.SERVER_ERROR);
        }

        @Test
        @DisplayName("识别 503 状态码")
        void serverError503() {
            assertThat(ErrorClassifier.classify("HTTP 503: Service Unavailable"))
                    .isEqualTo(ErrorClassification.SERVER_ERROR);
        }

        @Test
        @DisplayName("识别中文 服务暂时不可用")
        void serverErrorChinese() {
            assertThat(ErrorClassifier.classify("服务暂时不可用"))
                    .isEqualTo(ErrorClassification.SERVER_ERROR);
        }
    }

    @Nested
    @DisplayName("NETWORK_ERROR 分类")
    class NetworkErrorTests {

        @Test
        @DisplayName("识别 connection timeout")
        void connectionTimeout() {
            assertThat(ErrorClassifier.classify("connection timeout: failed to reach server"))
                    .isEqualTo(ErrorClassification.NETWORK_ERROR);
        }

        @Test
        @DisplayName("识别 network error")
        void networkError() {
            assertThat(ErrorClassifier.classify("network error: socket closed"))
                    .isEqualTo(ErrorClassification.NETWORK_ERROR);
        }

        @Test
        @DisplayName("识别 connect exception")
        void connectException() {
            assertThat(ErrorClassifier.classify("connect exception: refused"))
                    .isEqualTo(ErrorClassification.NETWORK_ERROR);
        }

        @Test
        @DisplayName("识别中文 连接超时")
        void networkErrorChinese() {
            assertThat(ErrorClassifier.classify("连接超时，请检查网络"))
                    .isEqualTo(ErrorClassification.NETWORK_ERROR);
        }
    }

    @Nested
    @DisplayName("UNKNOWN 分类")
    class UnknownTests {

        @Test
        @DisplayName("无法识别的错误 → UNKNOWN")
        void unknownError() {
            assertThat(ErrorClassifier.classify("something completely unexpected happened"))
                    .isEqualTo(ErrorClassification.UNKNOWN);
        }

        @Test
        @DisplayName("空消息 → UNKNOWN")
        void emptyMessage() {
            assertThat(ErrorClassifier.classify("")).isEqualTo(ErrorClassification.UNKNOWN);
        }

        @Test
        @DisplayName("null → UNKNOWN")
        void nullMessage() {
            assertThat(ErrorClassifier.classify(null)).isEqualTo(ErrorClassification.UNKNOWN);
        }
    }

    @Nested
    @DisplayName("分类优先级")
    class PriorityTests {

        @Test
        @DisplayName("PTL 优先级高于 RATE_LIMIT")
        void ptlOverRateLimit() {
            // "context length exceeded" 是 PTL，即使消息也含 rate limit 关键词
            assertThat(ErrorClassifier.classify("context length exceeded due to rate limit"))
                    .isEqualTo(ErrorClassification.PTL);
        }

        @Test
        @DisplayName("RATE_LIMIT 优先级高于 SERVER_ERROR")
        void rateLimitOverServerError() {
            assertThat(ErrorClassifier.classify("rate limit: 500 internal server error"))
                    .isEqualTo(ErrorClassification.RATE_LIMIT);
        }

        @Test
        @DisplayName("SERVER_ERROR 优先级高于 NETWORK_ERROR")
        void serverErrorOverNetworkError() {
            assertThat(ErrorClassifier.classify("internal server error and connection timeout"))
                    .isEqualTo(ErrorClassification.SERVER_ERROR);
        }
    }
}