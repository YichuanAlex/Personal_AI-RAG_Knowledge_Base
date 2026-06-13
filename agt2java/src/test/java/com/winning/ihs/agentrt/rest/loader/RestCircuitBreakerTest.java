package com.winning.ihs.agentrt.rest.loader;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RestCircuitBreakerTest {

    @Test
    void opensAfterThresholdFailures() {
        RestCircuitBreaker cb = new RestCircuitBreaker("p1", 3, 60_000);
        assertThat(cb.allowCall()).isTrue();
        cb.recordFailure();
        cb.recordFailure();
        assertThat(cb.allowCall()).isTrue();
        cb.recordFailure();
        assertThat(cb.getState()).isEqualTo(RestCircuitBreaker.State.OPEN);
        assertThat(cb.allowCall()).isFalse();
    }

    @Test
    void successResetsBreaker() {
        RestCircuitBreaker cb = new RestCircuitBreaker("p1", 2, 60_000);
        cb.recordFailure();
        cb.recordFailure();
        assertThat(cb.getState()).isEqualTo(RestCircuitBreaker.State.OPEN);
        cb.recordSuccess();
        assertThat(cb.getState()).isEqualTo(RestCircuitBreaker.State.CLOSED);
        assertThat(cb.allowCall()).isTrue();
    }
}
