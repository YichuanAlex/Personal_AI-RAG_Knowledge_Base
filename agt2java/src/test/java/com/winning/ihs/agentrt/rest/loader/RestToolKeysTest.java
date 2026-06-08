package com.winning.ihs.agentrt.rest.loader;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RestToolKeysTest {

    @Test
    void buildAndParseRoundTrip() {
        String key = RestToolKeys.build("winning-winex-ipt-pbc", "winning-winex-ipt", "listOrdersUsingGET");
        assertThat(key).isEqualTo("winning-winex-ipt-pbc__winning-winex-ipt__listOrdersUsingGET");
        RestToolKeys.Parsed parsed = RestToolKeys.parse(key);
        assertThat(parsed).isNotNull();
        assertThat(parsed.partitionCode()).isEqualTo("winning-winex-ipt-pbc");
        assertThat(parsed.swaggerGroup()).isEqualTo("winning-winex-ipt");
        assertThat(parsed.operationId()).isEqualTo("listOrdersUsingGET");
    }

    @Test
    void parseRejectsInvalidKeys() {
        assertThat(RestToolKeys.parse(null)).isNull();
        assertThat(RestToolKeys.parse("")).isNull();
        assertThat(RestToolKeys.parse("only_two__parts")).isNull();
    }

    @Test
    void sanitizeReplacesUnsafeChars() {
        assertThat(RestToolKeys.sanitize("a/b c")).isEqualTo("a_b_c");
    }
}
