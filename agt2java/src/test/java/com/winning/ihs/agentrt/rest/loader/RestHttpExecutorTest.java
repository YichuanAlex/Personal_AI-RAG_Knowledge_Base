package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.rest.model.RestOperation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RestHttpExecutorTest {

    @Test
    void requestBuilderIntegrationKeepsHeadersOutOfBody() throws Exception {
        RestOperation op = new RestOperation("p", "g", "/api/save", "POST", "save", "", "",
                List.of(), "", List.of(
                new com.winning.ihs.agentrt.rest.model.RestParameter("W-FLOW", "header", false, "string", ""),
                new com.winning.ihs.agentrt.rest.model.RestParameter("inputDTO", "body", true, "object", "")));

        RestRequestBuilder.RequestParts parts = RestRequestBuilder.build(op, Map.of(
                "W-FLOW", "default",
                "inputDTO", Map.of("id", 1)));

        assertThat(parts.headers()).containsEntry("W-FLOW", "default");
        assertThat(parts.bodyJson()).doesNotContain("W-FLOW");
        assertThat(parts.bodyJson()).isEqualTo("{\"id\":1}");
    }

    @Test
    void substitutePathReplacesNamedSegments() {
        String path = RestHttpExecutor.substitutePath("/api/orders/{orderId}/items/{itemId}",
                Map.of("orderId", "O1", "itemId", 99));
        assertThat(path).isEqualTo("/api/orders/O1/items/99");
    }

    @Test
    void resolveHeadersOmitsAuthWhenNoSessionContext() {
        RestAuthProvider previous = RestAuthProvider.INSTANCE;
        try {
            RestAuthProvider.INSTANCE = null;
            Map<String, String> headers = RestHttpExecutor.resolveHeaders(Map.of("X-LOCALE", "zh_CN"), null);
            assertThat(headers).containsEntry("X-LOCALE", "zh_CN");
            assertThat(headers).doesNotContainKey("Authorization");
        } finally {
            RestAuthProvider.INSTANCE = previous;
        }
    }

    @Test
    void resolveHeadersUsesSessionAuthWhenValid() {
        SessionRestAuthContext ctx = new SessionRestAuthContext();
        ctx.setBearerToken("Bearer session-token");
        ctx.setExpireTimeEpochMs(java.time.Instant.now().plusSeconds(3600).toEpochMilli());
        Map<String, String> headers = RestHttpExecutor.resolveHeaders(Map.of(), ctx);
        assertThat(headers.get("Authorization")).isEqualTo("Bearer session-token");
    }

    @Test
    void substitutePathLeavesMissingParamsEmpty() {
        String path = RestHttpExecutor.substitutePath("/api/{id}", Map.of());
        assertThat(path).isEqualTo("/api/");
    }
}
