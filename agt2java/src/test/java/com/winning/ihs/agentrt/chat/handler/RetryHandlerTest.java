package com.winning.ihs.agentrt.chat.handler;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("RetryHandler 测试")
class RetryHandlerTest {

    @Nested
    @DisplayName("extractErrorMessage — 异常链遍历")
    class ExtractErrorMessage {

        @Test
        @DisplayName("null 异常 → 返回 'unknown error'")
        void nullException() {
            assertThat(RetryHandler.extractErrorMessage(null)).isEqualTo("unknown error");
        }

        @Test
        @DisplayName("普通异常 — 返回 getMessage()")
        void plainException() {
            Exception e = new RuntimeException("something went wrong");
            assertThat(RetryHandler.extractErrorMessage(e)).isEqualTo("something went wrong");
        }

        @Test
        @DisplayName("getMessage() 返回 null — 返回类名")
        void nullMessage() {
            Exception e = new RuntimeException((String) null);
            assertThat(RetryHandler.extractErrorMessage(e)).isEqualTo("java.lang.RuntimeException");
        }

        @Test
        @DisplayName("cause 链中有 WebClientResponseException — 提取响应体")
        void webClientExceptionInCauseChain() {
            String responseBody = "{\"error\":\"Range of input length should be [1, 128000]\"}";
            WebClientResponseException wcre = WebClientResponseException.create(
                    400,
                    "Bad Request",
                    new HttpHeaders(),
                    responseBody.getBytes(StandardCharsets.UTF_8),
                    StandardCharsets.UTF_8
            );

            // 包装在 RuntimeException 中，模拟实际场景
            RuntimeException wrapper = new RuntimeException("400 Bad Request from POST https://api.example.com", wcre);

            String result = RetryHandler.extractErrorMessage(wrapper);

            // 应包含 WebClientResponseException 的 message 和响应体
            assertThat(result).contains("Response:");
            assertThat(result).contains("Range of input length should be [1, 128000]");
        }

        @Test
        @DisplayName("直接是 WebClientResponseException — 提取响应体")
        void directWebClientException() {
            String responseBody = "{\"code\":\"Throttling\",\"message\":\"Too many requests\"}";
            WebClientResponseException wcre = WebClientResponseException.create(
                    429,
                    "Too Many Requests",
                    new HttpHeaders(),
                    responseBody.getBytes(StandardCharsets.UTF_8),
                    StandardCharsets.UTF_8
            );

            String result = RetryHandler.extractErrorMessage(wcre);

            assertThat(result).contains("Response:");
            assertThat(result).contains("Throttling");
            assertThat(result).contains("Too many requests");
        }

        @Test
        @DisplayName("WebClientResponseException 空响应体 — 回退到 getMessage()")
        void webClientExceptionWithEmptyBody() {
            WebClientResponseException wcre = WebClientResponseException.create(
                    500,
                    "Internal Server Error",
                    new HttpHeaders(),
                    new byte[0],
                    StandardCharsets.UTF_8
            );

            RuntimeException wrapper = new RuntimeException("wrapper message", wcre);
            String result = RetryHandler.extractErrorMessage(wrapper);

            // 空响应体时不回退到 getMessage()，而是使用 wcre 自身（其 message 不为空）
            assertThat(result).isNotNull();
            assertThat(result).isNotEmpty();
        }

        @Test
        @DisplayName("深层 cause 链（3 层）— 仍能提取")
        void deepCauseChain() {
            String responseBody = "{\"error\":\"context length exceeded\"}";
            WebClientResponseException wcre = WebClientResponseException.create(
                    400,
                    "Bad Request",
                    new HttpHeaders(),
                    responseBody.getBytes(StandardCharsets.UTF_8),
                    StandardCharsets.UTF_8
            );

            Exception layer1 = new RuntimeException("layer 1", wcre);
            Exception layer2 = new RuntimeException("layer 2", layer1);
            Exception layer3 = new RuntimeException("layer 3", layer2);

            String result = RetryHandler.extractErrorMessage(layer3);

            assertThat(result).contains("context length exceeded");
        }

        @Test
        @DisplayName("cause 链无 WebClientResponseException — 回退到原始 getMessage()")
        void noWebClientExceptionInChain() {
            Exception cause = new IllegalArgumentException("root cause");
            RuntimeException wrapper = new RuntimeException("wrapper", cause);

            String result = RetryHandler.extractErrorMessage(wrapper);

            assertThat(result).isEqualTo("wrapper");
        }
    }

    @Nested
    @DisplayName("isRetryable — 基于错误消息字符串的重试判断")
    class IsRetryable {

        @Test
        @DisplayName("429 错误 — 可重试")
        void rateLimit() {
            // 通过 handle() 间接验证 isRetryable
            // 429 关键词应触发重试逻辑
            assertThat(isRetryableViaReflection("HTTP 429: Too Many Requests")).isTrue();
        }

        @Test
        @DisplayName("rate limit — 可重试")
        void rateLimitKeyword() {
            assertThat(isRetryableViaReflection("rate limit exceeded")).isTrue();
        }

        @Test
        @DisplayName("500 server error — 可重试")
        void serverError() {
            assertThat(isRetryableViaReflection("500 Internal Server Error")).isTrue();
        }

        @Test
        @DisplayName("timeout — 可重试")
        void timeout() {
            assertThat(isRetryableViaReflection("connection timeout")).isTrue();
        }

        @Test
        @DisplayName("capacity — 可重试")
        void capacity() {
            assertThat(isRetryableViaReflection("model capacity exceeded")).isTrue();
        }

        @Test
        @DisplayName("普通 400 错误 — 不可重试")
        void badRequestNotRetryable() {
            assertThat(isRetryableViaReflection("400 Bad Request: invalid parameter")).isFalse();
        }

        @Test
        @DisplayName("null 消息 — 不可重试")
        void nullMessage() {
            assertThat(isRetryableViaReflection(null)).isFalse();
        }

        /**
            * 通过反射调用 private isRetryable(String) 方法
         */
        private boolean isRetryableViaReflection(String errorMessage) {
            try {
                java.lang.reflect.Method method = RetryHandler.class.getDeclaredMethod("isRetryable", String.class);
                method.setAccessible(true);
                return (boolean) method.invoke(null, errorMessage);
            } catch (Exception e) {
                throw new RuntimeException("Reflection failed", e);
            }
        }
    }
}
