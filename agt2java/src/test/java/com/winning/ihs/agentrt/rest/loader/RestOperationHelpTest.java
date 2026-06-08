package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.rest.model.RestEndpoint;
import com.winning.ihs.agentrt.rest.model.RestOperation;
import com.winning.ihs.agentrt.rest.model.RestPartition;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RestOperationHelpTest {

    @Test
    void buildHelpIncludesPathParamsAndHint() {
        RestOperation op = new RestOperation(
                "test-pbc", "demo-group", "/api/orders/{orderId}", "GET",
                "getOrderUsingGET", "Get order", "", List.of("orders"), "");
        RestPartition partition = new RestPartition(
                "test-pbc", "test-pbc", "Test", "/api", "/v2/api-docs", true,
                new RestEndpoint("127.0.0.1", 9430, "svc", "2026-06-08"), List.of());

        Map<String, Object> help = RestOperationHelp.buildHelp(op, partition);
        assertThat(help.get("pathParams")).isEqualTo(List.of("orderId"));
        assertThat(help).containsKey("inputSchema");
        assertThat(String.valueOf(help.get("argumentsHint"))).contains("orderId");
        assertThat(String.valueOf(help.get("fullUrl"))).contains("/api/orders/{orderId}");
    }
}
