package com.winning.ihs.agentrt.rest.model;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RestPartitionTest {

    @Test
    void consulLookupKeyUsesExplicitValueOrUnknownFallback() {
        RestPartition unknown = new RestPartition(
                "unknown", "unknown", "", "", "/v2/api-docs", false, "",
                null, List.of("winning-cloud-gateway", "other"));
        assertThat(unknown.consulLookupKey()).isEqualTo("winning-cloud-gateway");

        RestPartition explicit = new RestPartition(
                "unknown", "unknown", "", "", "/v2/api-docs", false, "custom-lookup",
                null, List.of("winning-cloud-gateway"));
        assertThat(explicit.consulLookupKey()).isEqualTo("custom-lookup");

        RestPartition normal = new RestPartition(
                "winning-ipt-his-outp-pbc", "winning-ipt-his-outp-pbc", "", "", "/v2/api-docs",
                false, "", null, List.of("svc-a"));
        assertThat(normal.consulLookupKey()).isEqualTo("winning-ipt-his-outp-pbc");
    }

    @Test
    void isCallableUsesStaticEndpointForGateway() {
        RestPartition gateway = new RestPartition(
                "gateway-winex-base", "gateway-winex-base", "", "", "", true, "",
                new RestEndpoint("127.0.0.1", 8094, "gw"), List.of());
        assertThat(gateway.isCallable(AgentRTProp.INSTANCE)).isTrue();
        assertThat(gateway.isConsulResolvable(AgentRTProp.INSTANCE)).isFalse();
    }
}
