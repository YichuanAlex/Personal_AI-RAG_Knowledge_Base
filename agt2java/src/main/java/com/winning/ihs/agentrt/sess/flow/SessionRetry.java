package com.winning.ihs.agentrt.sess.flow;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/**
    * Session retry logic — provides retry decision, exponential backoff
    * and provider-specific max attempt configuration
 */
// 会话重试逻辑，提供重试决策、指数退避和提供者相关的最大尝试次数配置
public class SessionRetry {
    private static final Logger log = LoggerFactory.getLogger(SessionRetry.class); // 日志记录器

    private static final long MAX_BACKOFF_MS = 30_000L; // 最大退避延迟上限（30秒）
    private static final int DEFAULT_MAX_ATTEMPTS = 3; // 默认最大重试次数

    /**
        * Determine if a retry should be attempted based on the exception, current attempt, and max attempts
        * @param e          the exception that occurred
        * @param attempt    the current attempt number (0-based)
        * @param maxAttempts the maximum number of retry attempts
        * @return true if a retry should be attempted
     */
    // 判断是否应重试：网络/超时类异常可重试，已达到最大次数则不重试
    public boolean shouldRetry(Exception e, int attempt, int maxAttempts) {
        if (attempt >= maxAttempts) {
            log.warn("Max retry attempts ({}) reached, not retrying", maxAttempts);
            return false;
        }
        // Network-related and timeout exceptions are retryable
        if (e instanceof java.net.SocketTimeoutException ||
            e instanceof java.net.ConnectException ||
            e instanceof java.io.IOException) {
            return true;
        }
        // Exceptions with timeout or connection in their class name are retryable
        String className = e.getClass().getName();
        if (className.contains("Timeout") || className.contains("Connection") || className.contains("Retryable")) {
            return true;
        }
        // Default: do not retry unknown exceptions
        log.warn("Exception type {} is not retryable", className);
        return false;
    }

    /**
        * Calculate exponential backoff delay in milliseconds
        * Formula: 1000 * 2^attempt, capped at 30000ms
        * @param attempt the current attempt number (0-based)
        * @return the backoff delay in milliseconds, capped at 30000
     */
    // 计算指数退避延迟：公式为 1000 * 2^attempt，上限 30 秒
    public long getBackoffMs(int attempt) {
        long delay = 1000L * (1L << attempt);
        return Math.min(delay, MAX_BACKOFF_MS);
    }

    /**
        * Get the maximum retry attempts for a given provider
        * @param providerId the provider identifier (e.g. "anthropic", "openai")
        * @return the max attempts for the provider, defaults to 3
     */
    // 获取指定提供者的最大重试次数，当前统一返回默认值，未来可扩展提供者特定配置
    public int getMaxAttempts(String providerId) {
        // Provider-specific overrides could be added here in the future
        return DEFAULT_MAX_ATTEMPTS;
    }
}