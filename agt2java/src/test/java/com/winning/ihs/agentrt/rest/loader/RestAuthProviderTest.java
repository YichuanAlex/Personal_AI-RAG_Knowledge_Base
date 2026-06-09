package com.winning.ihs.agentrt.rest.loader;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class RestAuthProviderTest {

    @Test
    void normalizeBearerAddsPrefix() {
        assertThat(RestAuthProvider.normalizeBearer("abc")).isEqualTo("Bearer abc");
        assertThat(RestAuthProvider.normalizeBearer("Bearer xyz")).isEqualTo("Bearer xyz");
        assertThat(RestAuthProvider.normalizeBearer("bearer t")).isEqualTo("Bearer t");
    }

    @Test
    void mergeHeadersRespectsPriority() {
        Map<String, String> defaults = Map.of("W-FLOW", "default", "X-DEBUG", "false");
        Map<String, String> request = Map.of("W-FLOW", "canary", "X-LOCALE", "zh_CN");

        Map<String, String> merged = RestAuthProvider.mergeHeaders(
                defaults, "Bearer token123", request);

        assertThat(merged.get("W-FLOW")).isEqualTo("canary");
        assertThat(merged.get("X-DEBUG")).isEqualTo("false");
        assertThat(merged.get("X-LOCALE")).isEqualTo("zh_CN");
        assertThat(merged.get("Authorization")).isEqualTo("Bearer token123");
    }

    @Test
    void computeExpireTimeHonorsShortServerTtl() {
        Instant before = Instant.now();
        Instant expire58 = RestAuthProvider.computeExpireTime(58);
        // 58s token，buffer=max(5,58/5)=11 → 约 47s 后刷新
        assertThat(Duration.between(before, expire58).toSeconds())
                .isCloseTo(47L, within(2L));

        Instant expire7200 = RestAuthProvider.computeExpireTime(7200);
        assertThat(Duration.between(before, expire7200).toSeconds())
                .isCloseTo(7140L, within(2L));
    }

    @Test
    void mergeHeadersDoesNotOverrideExplicitAuthorization() {
        Map<String, String> request = new LinkedHashMap<>();
        request.put("Authorization", "Bearer from-args");

        Map<String, String> merged = RestAuthProvider.mergeHeaders(
                Map.of(), "Bearer from-provider", request);

        assertThat(merged.get("Authorization")).isEqualTo("Bearer from-args");
    }
}
