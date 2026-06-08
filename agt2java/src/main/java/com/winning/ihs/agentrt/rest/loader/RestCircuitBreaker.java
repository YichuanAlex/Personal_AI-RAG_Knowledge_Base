package com.winning.ihs.agentrt.rest.loader;

import java.time.Instant;

/** Rest 分区熔断器 — 对齐 McpCircuitBreaker，按 partition 隔离故障 */
public class RestCircuitBreaker {

    public enum State {
        CLOSED, OPEN, HALF_OPEN
    }

    private final String partitionCode;
    private final int threshold;
    private final long cooldownMs;
    private State state = State.CLOSED;
    private int consecutiveFailures;
    private Instant openedAt;

    public RestCircuitBreaker(String partitionCode, int threshold, long cooldownMs) {
        this.partitionCode = partitionCode;
        this.threshold = threshold;
        this.cooldownMs = cooldownMs;
    }

    public synchronized boolean allowCall() {
        return switch (state) {
            case CLOSED -> true;
            case OPEN -> {
                if (Instant.now().isAfter(openedAt.plusMillis(cooldownMs))) {
                    state = State.HALF_OPEN;
                    yield true;
                }
                yield false;
            }
            case HALF_OPEN -> false;
        };
    }

    public synchronized void recordSuccess() {
        state = State.CLOSED;
        consecutiveFailures = 0;
        openedAt = null;
    }

    public synchronized void recordFailure() {
        consecutiveFailures++;
        if (state == State.HALF_OPEN) {
            state = State.OPEN;
            openedAt = Instant.now();
        } else if (state == State.CLOSED && consecutiveFailures >= threshold) {
            state = State.OPEN;
            openedAt = Instant.now();
        }
    }

    public State getState() {
        return state;
    }

    public String getFailureMessage() {
        long remainingMs = openedAt != null
                ? cooldownMs - (Instant.now().toEpochMilli() - openedAt.toEpochMilli())
                : cooldownMs;
        return "REST partition " + partitionCode
                + " is temporarily unavailable (circuit breaker open, retry in "
                + Math.max(0, remainingMs / 1000) + "s)";
    }
}
