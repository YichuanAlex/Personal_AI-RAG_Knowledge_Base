package com.winning.ihs.agentrt.rest.loader;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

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
    void mergeHeadersDoesNotOverrideExplicitAuthorization() {
        Map<String, String> request = new LinkedHashMap<>();
        request.put("Authorization", "Bearer from-args");

        Map<String, String> merged = RestAuthProvider.mergeHeaders(
                Map.of(), "Bearer from-provider", request);

        assertThat(merged.get("Authorization")).isEqualTo("Bearer from-args");
    }
}
