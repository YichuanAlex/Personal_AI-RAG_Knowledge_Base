package com.winning.ihs.agentrt.chat.handler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import com.winning.ihs.agentrt.chat.loop.MainLoopRunner;
import com.winning.ihs.agentrt.chat.state.ProcessorContext;

/**
 * Retry handler. Mirrors TS RetryHandler.
 *
 * TS RetryHandler.handle(e, ctx):
 * 1. Convert error to MessageV2.fromError
 * 2. Check if error is retryable via SessionRetry.retryable(error)
 * 3. If retryable and attempts < RETRY_MAX_ATTEMPTS → sleep with backoff, return true (continue)
 * 4. If not retryable or max attempts reached → write error to message, publish Session.Event.Error, return false (break)
 *
 * P2 增强：遍历异常链查找 WebClientResponseException，提取 HTTP 响应体用于错误分类和日志。
 * DashScope 等 LLM 提供商返回 400 时，真正的错误信息在响应体中，e.getMessage() 只有 "400 Bad Request"。
 */
public class RetryHandler {
    private static final Logger log = LoggerFactory.getLogger(RetryHandler.class);

    /** 最大重试次数 — 对应 TS SessionRetry.RETRY_MAX_ATTEMPTS */
    private static final int RETRY_MAX_ATTEMPTS = 3;

    /**
     * Decide whether to retry on error.
     *
     * @param e    The exception that occurred
     * @param ctx  ProcessorContext (for attempt tracking and abort signal)
     * @return true if we should retry (continue loop), false if we should break
     */
    public static boolean handle(Exception e, ProcessorContext ctx) {
        if (MainLoopRunner.isAbortRequested(ctx.getSessionID())) {
            log.info("Abort detected, skip retry for session {}", ctx.getSessionID());
            ctx.getAssistantMessage().getInfo().setFinish("aborted");
            return false;
        }

        // P2 增强：提取完整错误信息（含 WebClientResponseException 响应体）
        String errorMessage = extractErrorMessage(e);

        // Check if error is retryable (rate limit, server errors)
        boolean retryable = isRetryable(errorMessage);

        if (retryable) {
            int nextAttempt = ctx.getAttempt() + 1;
            if (nextAttempt > RETRY_MAX_ATTEMPTS) {
                log.error("Retry limit reached ({}) for session {}", RETRY_MAX_ATTEMPTS, ctx.getSessionID());
                writeError(errorMessage, ctx);
                return false;
            }

            ctx.setAttempt(nextAttempt);
            long delay = calculateDelay(nextAttempt);

            log.warn("Retryable error on attempt {} for session {} (sleeping {}ms): {}",
                    nextAttempt, ctx.getSessionID(), delay, errorMessage);

            ctx.emit("prompt.retry", java.util.Map.of(
                    "attempt", nextAttempt,
                    "message", errorMessage,
                    "nextDelay", delay
            ));

            // Sleep with backoff (mirrors TS SessionRetry.sleep)
            try {
                Thread.sleep(delay);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                log.error("Retry sleep interrupted for session {}", ctx.getSessionID());
                return false;
            }
            return true; // retry
        }

        // Not retryable — write error and break
        log.error("Non-retryable error for session {}: {}", ctx.getSessionID(), errorMessage, e);
        writeError(errorMessage, ctx);
        return false;
    }

    /**
     * Write error to the assistant message. Mirrors TS msg.error = error + Bus.publish(Session.Event.Error)
     */
    private static void writeError(String errorMessage, ProcessorContext ctx) {
        ctx.getAssistantMessage().getInfo().setError(errorMessage);
        ctx.getAssistantMessage().getInfo().setFinish("error");

        ctx.emit("prompt.error", java.util.Map.of(
                "sessionID", ctx.getSessionID(),
                "error", errorMessage
        ));
    }

    /**
     * Check if an error message indicates a retryable error.
     * Rate limit errors (429), server errors (5xx), timeout errors are retryable.
     */
    private static boolean isRetryable(String errorMessage) {
        if (errorMessage == null) return false;
        String lower = errorMessage.toLowerCase();
        return lower.contains("rate limit") || lower.contains("too many requests") ||
               lower.contains("429") || lower.contains("server error") ||
               lower.contains("500") || lower.contains("502") ||
               lower.contains("503") || lower.contains("timeout") ||
               lower.contains("timeoutexception") || lower.contains("capacity");
    }

    /**
     * 从异常链中提取完整错误信息。
     *
     * <p>遍历异常 cause 链，查找 {@link WebClientResponseException}，
     * 提取 HTTP 响应体（包含 LLM 提供商的实际错误描述）。</p>
     *
     * <p>典型场景：DashScope 返回 400 时，{@code e.getMessage()} 仅为
     * "400 Bad Request from POST https://..."，但响应体包含
     * "Range of input length should be [1, 128000]" 等关键信息。</p>
     *
     * @param e 原始异常
     * @return 完整的错误信息字符串（含响应体），不会返回 null
     */
    public static String extractErrorMessage(Exception e) {
        if (e == null) return "unknown error";

        // 遍历 cause 链，查找 WebClientResponseException
        Throwable current = e;
        while (current != null) {
            if (current instanceof WebClientResponseException wcre) {
                String body = wcre.getResponseBodyAsString();
                if (body != null && !body.isBlank()) {
                    log.debug("Found WebClientResponseException in cause chain: status={}, body={}",
                            wcre.getStatusCode(), body);
                    return wcre.getMessage() + " | Response: " + body;
                }
            }
            current = current.getCause();
        }

        // 未找到 WebClientResponseException，使用原始消息
        String msg = e.getMessage();
        return msg != null ? msg : e.getClass().getName();
    }

    /**
     * Calculate backoff delay. Mirrors TS SessionRetry.delay(attempt, error).
     * Exponential backoff with jitter: baseDelay * 2^attempt + random jitter
     */
    private static long calculateDelay(int attempt) {
        long baseDelay = 1000; // 1 second base
        long exponentialDelay = baseDelay * (1L << (attempt - 1)); // 1s, 2s, 4s
        long jitter = (long) (Math.random() * baseDelay); // 0-1s jitter
        return exponentialDelay + jitter;
    }
}