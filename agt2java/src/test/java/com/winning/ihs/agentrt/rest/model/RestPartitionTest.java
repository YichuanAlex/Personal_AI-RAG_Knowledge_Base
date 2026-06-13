package com.winning.ihs.agentrt.rest.model;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RestPartitionTest {

    @Test
    void hasEndpointReturnsFalseWhenEndpointIsNull() {
        RestPartition part = new RestPartition(
                "test", "test", "", "", List.of(), "/v2/api-docs", false,
                null, List.of("svc-a"));
        assertThat(part.hasEndpoint()).isFalse();
    }

    @Test
    void hasEndpointReturnsTrueWhenEndpointIsValid() {
        RestPartition part = new RestPartition(
                "test", "test", "", "", List.of(), "/v2/api-docs", false,
                new RestEndpoint("127.0.0.1", 8094, "gw", null), List.of());
        assertThat(part.hasEndpoint()).isTrue();
    }

    @Test
    void hasEndpointReturnsFalseWhenEndpointIsInvalid() {
        RestPartition part = new RestPartition(
                "test", "test", "", "", List.of(), "/v2/api-docs", false,
                new RestEndpoint("", 0, "", null), List.of());
        assertThat(part.hasEndpoint()).isFalse();
    }

    @Test
    void consulServicesCanBeEmpty() {
        RestPartition part = new RestPartition(
                "test", "test", "", "", List.of(), "/v2/api-docs", false,
                null, List.of());
        assertThat(part.consulServices()).isEmpty();
    }
}