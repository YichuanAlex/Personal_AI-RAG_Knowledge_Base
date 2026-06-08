package com.winning.ihs.agentrt.rest.sync;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RestConsulClientTest {

    @Test
    void parseTagExtractsRegFromAndSerial() {
        List<String> tags = List.of(
                "regFrom=winning-winex-ipt-pbc",
                "X-INSTANCE-SERIAL=1527",
                "mode=aaio");
        assertThat(RestConsulClient.parseTag(tags, "regFrom")).isEqualTo("winning-winex-ipt-pbc");
        assertThat(RestConsulClient.parseSerial(tags)).isEqualTo(1527);
    }
}
