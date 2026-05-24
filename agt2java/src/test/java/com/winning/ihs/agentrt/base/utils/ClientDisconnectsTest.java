package com.winning.ihs.agentrt.base.utils;

import org.junit.jupiter.api.Test;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

class ClientDisconnectsTest {

    @Test
    void detectsAsyncRequestNotUsable() {
        assertThat(ClientDisconnects.isDisconnect(
                new AsyncRequestNotUsableException("disconnected client", null))).isTrue();
    }

    @Test
    void detectsBrokenPipe() {
        assertThat(ClientDisconnects.isDisconnect(new IOException("Broken pipe"))).isTrue();
    }

    @Test
    void ignoresOtherErrors() {
        assertThat(ClientDisconnects.isDisconnect(new IllegalStateException("boom"))).isFalse();
    }
}
