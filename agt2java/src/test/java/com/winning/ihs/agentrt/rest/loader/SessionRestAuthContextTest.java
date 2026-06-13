package com.winning.ihs.agentrt.rest.loader;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class SessionRestAuthContextTest {

    @Test
    void hasValidAuthWhenTokenPresentAndNotExpired() {
        SessionRestAuthContext ctx = new SessionRestAuthContext();
        ctx.setBearerToken("Bearer test-token");
        ctx.setExpireTimeEpochMs(Instant.now().plusSeconds(3600).toEpochMilli());
        assertThat(ctx.hasValidAuth()).isTrue();
        assertThat(ctx.publicView().get("status")).isEqualTo("logged_in");
    }

    @Test
    void hasValidAuthFalseWhenTokenExpired() {
        SessionRestAuthContext ctx = new SessionRestAuthContext();
        ctx.setBearerToken("Bearer test-token");
        ctx.setExpireTimeEpochMs(Instant.now().minusSeconds(60).toEpochMilli());
        assertThat(ctx.hasValidAuth()).isFalse();
        assertThat(ctx.isTokenExpiring()).isTrue();
        assertThat(ctx.publicView().get("status")).isEqualTo("logged_out");
    }

    @Test
    void hasValidAuthTrueWhenNoExpireTime() {
        SessionRestAuthContext ctx = new SessionRestAuthContext();
        ctx.setBearerToken("Bearer test-token");
        assertThat(ctx.hasValidAuth()).isTrue();
        assertThat(ctx.isTokenExpiring()).isFalse();
    }
}
