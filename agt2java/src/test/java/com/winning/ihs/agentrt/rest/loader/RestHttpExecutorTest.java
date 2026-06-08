package com.winning.ihs.agentrt.rest.loader;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RestHttpExecutorTest {

    @Test
    void substitutePathReplacesNamedSegments() {
        String path = RestHttpExecutor.substitutePath("/api/orders/{orderId}/items/{itemId}",
                Map.of("orderId", "O1", "itemId", 99));
        assertThat(path).isEqualTo("/api/orders/O1/items/99");
    }

    @Test
    void substitutePathLeavesMissingParamsEmpty() {
        String path = RestHttpExecutor.substitutePath("/api/{id}", Map.of());
        assertThat(path).isEqualTo("/api/");
    }
}
