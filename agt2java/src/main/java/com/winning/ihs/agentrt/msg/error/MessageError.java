package com.winning.ihs.agentrt.msg.error;

import com.winning.ihs.agentrt.msg.error.AuthError;

import com.winning.ihs.agentrt.msg.error.AbortedError;

import java.util.Map;

/**
 * Message errors — mirrors TS MessageError.ts 1:1.
 *
 * Defines APIError and the fromError() normalization function.
 * AbortedError and AuthError are in standalone files. Output-length errors map to APIError until aligned with TS.
 */
// 消息错误类，对应 TS 侧的 MessageError.ts，定义了 APIError 和 fromError() 标准化函数
public class MessageError {

    // ===== API错误 =====

    // API错误内部类，包含状态码、可重试标记、响应头、响应体等
    public static class APIError {
        private String name = "APIError"; // 错误名称，固定为 APIError
        private String message; // 错误描述信息
        private Integer statusCode; // HTTP 状态码
        private boolean isRetryable; // 是否可重试
        private Map<String, String> responseHeaders; // HTTP 响应头
        private String responseBody; // HTTP 响应体
        private Map<String, String> metadata; // 附加元数据

        public APIError() { }

        public APIError(String message, Integer statusCode, boolean isRetryable,
                        Map<String, String> responseHeaders, String responseBody,
                        Map<String, String> metadata) {
            this.message = message; this.statusCode = statusCode; this.isRetryable = isRetryable;
            this.responseHeaders = responseHeaders; this.responseBody = responseBody;
            this.metadata = metadata;
        }

        public Integer getStatusCode() { return statusCode; }
        public void setStatusCode(Integer statusCode) { this.statusCode = statusCode; }
        public boolean isRetryable() { return isRetryable; }
        public void setRetryable(boolean isRetryable) { this.isRetryable = isRetryable; }
        public Map<String, String> getResponseHeaders() { return responseHeaders; }
        public void setResponseHeaders(Map<String, String> responseHeaders) { this.responseHeaders = responseHeaders; }
        public String getResponseBody() { return responseBody; }
        public void setResponseBody(String responseBody) { this.responseBody = responseBody; }
        public Map<String, String> getMetadata() { return metadata; }
        public void setMetadata(Map<String, String> metadata) { this.metadata = metadata; }

        public static APIErrorBuilder builder() { return new APIErrorBuilder(); }
    }

    // API错误的构建器类
    public static class APIErrorBuilder {
        private String message; private Integer statusCode; private boolean isRetryable;
        private Map<String, String> responseHeaders; private String responseBody;
        private Map<String, String> metadata;

        public APIErrorBuilder message(String message) { this.message = message; return this; }
        public APIErrorBuilder statusCode(Integer statusCode) { this.statusCode = statusCode; return this; }
        public APIErrorBuilder isRetryable(boolean isRetryable) { this.isRetryable = isRetryable; return this; }
        public APIErrorBuilder responseHeaders(Map<String, String> responseHeaders) { this.responseHeaders = responseHeaders; return this; }
        public APIErrorBuilder responseBody(String responseBody) { this.responseBody = responseBody; return this; }
        public APIErrorBuilder metadata(Map<String, String> metadata) { this.metadata = metadata; return this; }
        public APIError build() {
            return new APIError(message, statusCode, isRetryable, responseHeaders, responseBody, metadata);
        }
    }

    // ===== 错误标准化转换函数 =====

    // 将异常转换为标准化的错误对象（AbortedError、AuthError 或 APIError）
    public static Object fromError(Throwable e, String providerID) {
        // 判断是否为中止类型错误（Cancellation 或包含 Abort/Cancel/Interrupt）
        if (e instanceof java.util.concurrent.CancellationException || isAbortError(e)) {
            return AbortedError.builder()
                    .message(e.getMessage() != null ? e.getMessage() : "Aborted")
                    .build();
        }
        // 判断是否为认证类错误
        if (isAuthError(e)) {
            return AuthError.builder()
                    .providerID(providerID)
                    .message(e.getMessage() != null ? e.getMessage() : "Authentication failed")
                    .build();
        }
        // 判断是否为 API 调用类错误
        if (isApiCallError(e)) {
            String message = extractApiErrorMessage(e);
            boolean retryable = isRetryableApiError(e, message);
            return APIError.builder().message(message).statusCode(extractStatusCode(e))
                    .isRetryable(retryable).build();
        }
        String raw = e.toString();
        // 检查原始错误信息中是否包含速率限制关键词
        if (detectRateLimitMessage(raw) || detectOverloadMessage(raw)) {
            return APIError.builder().message(raw).isRetryable(true).build();
        }
        return APIError.builder().message(raw).isRetryable(false).build();
    }

    // ===== 私有辅助方法 =====

    // 检测消息中是否包含速率限制相关关键词（rate limit、too many requests 等）
    static boolean detectRateLimitMessage(String message) {
        if (message == null || message.isEmpty()) return false;
        String lower = message.toLowerCase();
        return (lower.contains("rate") && (lower.contains("limit") || lower.contains("increased") || lower.contains("too quickly")))
                || lower.contains("too many requests");
    }

    // 检测消息中是否包含过载/不可用相关关键词（overloaded、unavailable、exhausted）
    static boolean detectOverloadMessage(String message) {
        if (message == null || message.isEmpty()) return false;
        String lower = message.toLowerCase();
        return lower.contains("overloaded") || lower.contains("unavailable") || lower.contains("exhausted");
    }

    // 根据类名判断是否为中止类错误（Abort、Cancel、Interrupt）
    private static boolean isAbortError(Throwable e) {
        String className = e.getClass().getSimpleName();
        return className.contains("Abort") || className.contains("Cancel") || className.contains("Interrupt");
    }

    // 根据类名或消息内容判断是否为认证类错误（Auth、Credential、ApiKey 等）
    private static boolean isAuthError(Throwable e) {
        String className = e.getClass().getSimpleName();
        String message = e.getMessage() != null ? e.getMessage().toLowerCase() : "";
        return className.contains("Auth") || className.contains("Credential") || className.contains("ApiKey")
                || className.contains("LoadAPI") || message.contains("api key") || message.contains("authentication");
    }

    // 根据类名判断是否为 API 调用类错误（ApiCall、ApiException、HttpException、ClientException）
    private static boolean isApiCallError(Throwable e) {
        String className = e.getClass().getSimpleName();
        return className.contains("ApiCall") || className.contains("ApiException")
                || className.contains("HttpException") || className.contains("ClientException");
    }

    // 提取 API 错误消息，若消息为空则返回 "Unknown error"
    private static String extractApiErrorMessage(Throwable e) {
        String msg = e.getMessage();
        return (msg == null || msg.isEmpty()) ? "Unknown error" : msg.trim();
    }

    // 通过反射尝试从异常中提取 HTTP 状态码（getStatusCode、getStatusCode、getStatus、getCode）
    private static Integer extractStatusCode(Throwable e) {
        try {
            if (e.getClass().getMethod("getStatusCode") != null) {
                Object result = e.getClass().getMethod("getStatusCode").invoke(e);
                if (result instanceof Integer) return (Integer) result;
                if (result instanceof Number) return ((Number) result).intValue();
            }
        } catch (Exception ignored) { }
        try {
            for (String fieldName : new String[]{"statusCode", "status", "code"}) {
                try {
                    String methodName = "get" + fieldName.substring(0, 1).toUpperCase() + fieldName.substring(1);
                    Object result = e.getClass().getMethod(methodName).invoke(e);
                    if (result instanceof Integer) return (Integer) result;
                    if (result instanceof Number) return ((Number) result).intValue();
                } catch (Exception ignored2) { }
            }
        } catch (Exception ignored) { }
        return null;
    }

    // 判断 API 错误是否可重试（状态码 429 或 5xx，或包含速率限制/过载关键词）
    private static boolean isRetryableApiError(Throwable e, String message) {
        Integer status = extractStatusCode(e);
        if (status != null) {
            if (status == 429) return true;
            if (status >= 500 && status < 600) return true;
        }
        return detectRateLimitMessage(message) || detectOverloadMessage(message);
    }
}