package com.winning.ihs.agentrt.core.provider;

/**
 * Provider 错误类型 — 对应 TS 端 provider/core/ProviderErrors.ts。
 *
 * TS ProviderErrors 定义 Provider 操作的错误类型：
 * - ProviderError、ProviderAuthError、ProviderModelNotFoundError
 *
 * Java 适配：结构化一对一对齐。
 */
public class ProviderErrors {

    /**
     * 通用 Provider 错误 — 对应 TS 端 ProviderError。
     */
    public static class ProviderError extends RuntimeException {
        private final String providerID;  // Provider 标识

        public ProviderError(String providerID, String message) {
            super(message);
            this.providerID = providerID;
        }

        public ProviderError(String providerID, String message, Throwable cause) {
            super(message, cause);
            this.providerID = providerID;
        }

        public String getProviderID() {
            return providerID;
        }
    }

    /**
     * 认证错误 — 对应 TS 端 ProviderAuthError。
     */
    public static class ProviderAuthError extends ProviderError {
        private final String authType;  // 认证类型

        public ProviderAuthError(String providerID, String authType, String message) {
            super(providerID, message);
            this.authType = authType;
        }

        public String getAuthType() {
            return authType;
        }
    }

    /**
     * Model 未找到错误 — 对应 TS 端 ProviderModelNotFoundError。
     */
    public static class ProviderModelNotFoundError extends ProviderError {
        private final String modelID;  // 未找到的 Model 标识

        public ProviderModelNotFoundError(String providerID, String modelID) {
            super(providerID, "Model not found: " + modelID + " for provider: " + providerID);
            this.modelID = modelID;
        }

        public String getModelID() {
            return modelID;
        }
    }

    /**
     * 速率限制错误 — 对应 TS 端 ProviderRateLimitError。
     */
    public static class ProviderRateLimitError extends ProviderError {
        private final int retryAfterMs;  // 建议等待重试的毫秒数

        public ProviderRateLimitError(String providerID, int retryAfterMs) {
            super(providerID, "Rate limit exceeded for provider: " + providerID);
            this.retryAfterMs = retryAfterMs;
        }

        public int getRetryAfterMs() {
            return retryAfterMs;
        }
    }
}