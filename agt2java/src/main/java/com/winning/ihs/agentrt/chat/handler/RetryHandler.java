package com.winning.ihs.agentrt.chat.handler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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
        // Check if error is retryable (rate limit, server errors)
        boolean retryable = isRetryable(e);

        if (retryable) {
            int nextAttempt = ctx.getAttempt() + 1;
            if (nextAttempt > RETRY_MAX_ATTEMPTS) {
                log.error("Retry limit reached ({}) for session {}", RETRY_MAX_ATTEMPTS, ctx.getSessionID());
                writeError(e, ctx);
                return false;
            }

            ctx.setAttempt(nextAttempt);
            long delay = calculateDelay(nextAttempt);

            log.warn("Retryable error on attempt {} for session {} (sleeping {}ms): {}",
                    nextAttempt, ctx.getSessionID(), delay, e.getMessage());

            ctx.emit("prompt.retry", java.util.Map.of(
                    "attempt", nextAttempt,
                    "message", e.getMessage(),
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
        log.error("Non-retryable error for session {}: {}", ctx.getSessionID(), e.getMessage(), e);
        writeError(e, ctx);
        return false;
    }

    /**
     * Write error to the assistant message. Mirrors TS msg.error = error + Bus.publish(Session.Event.Error)
     */
    private static void writeError(Exception e, ProcessorContext ctx) {
        ctx.getAssistantMessage().getInfo().setError(e.getMessage());
        ctx.getAssistantMessage().getInfo().setFinish("error");

        ctx.emit("prompt.error", java.util.Map.of(
                "sessionID", ctx.getSessionID(),
                "error", e.getMessage()
        ));
    }

    /**
     * Check if an exception is retryable. Mirrors TS SessionRetry.retryable().
     * Rate limit errors (429), server errors (5xx), timeout errors are retryable.
     */
    private static boolean isRetryable(Exception e) {
        // Common retryable patterns:
        if (e instanceof java.net.SocketTimeoutException) return true;
        if (e instanceof java.io.IOException) return true;
        if (e instanceof java.util.concurrent.TimeoutException) return true;
        if (e instanceof java.util.concurrent.ExecutionException
                && e.getCause() instanceof java.util.concurrent.TimeoutException) {
            return true;
        }

        // Check error message for rate-limit indicators
        String msg = e.getMessage();
        if (msg == null) return false;
        String lower = msg.toLowerCase();
        return lower.contains("rate limit") || lower.contains("too many requests") ||
               lower.contains("429") || lower.contains("server error") ||
               lower.contains("500") || lower.contains("502") ||
               lower.contains("503") || lower.contains("timeout") ||
               lower.contains("timeoutexception") || lower.contains("capacity");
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