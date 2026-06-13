package com.winning.ihs.agentrt.rest.loader;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RestAuthJwtHelperTest {

    @Test
    void parseExpFromJwtPayload() {
        String jwt = "eyJhbGciOiJIUzI1NiJ9."
                + "eyJleHAiOjE3ODEzNDcwOTd9."
                + "signature";
        Long exp = RestAuthJwtHelper.parseExpireEpochMs("Bearer " + jwt);
        assertThat(exp).isEqualTo(1781347097000L);
    }

    @Test
    void returnsNullForNonJwt() {
        assertThat(RestAuthJwtHelper.parseExpireEpochMs("Bearer plain-token")).isNull();
    }
}
