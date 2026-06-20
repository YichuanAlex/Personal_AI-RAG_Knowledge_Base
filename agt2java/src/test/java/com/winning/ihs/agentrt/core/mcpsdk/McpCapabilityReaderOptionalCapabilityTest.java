package com.winning.ihs.agentrt.core.mcpsdk;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class McpCapabilityReaderOptionalCapabilityTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "Method not found",
            "Failed to handle request: Missing handler for request type: prompts/list",
            "Failed to handle request: Missing handler for request type: resources/list",
            "missing handler for request type: prompts/list"
    })
    void isOptionalCapabilityUnavailable_recognizesUnsupportedOptionalMethods(String message) {
        assertThat(McpCapabilityReader.isOptionalCapabilityUnavailable(new RuntimeException(message))).isTrue();
    }

    @Test
    void isOptionalCapabilityUnavailable_recognizesCauseMessage() {
        Exception e = new RuntimeException("wrapper", new IllegalStateException("Method not found"));
        assertThat(McpCapabilityReader.isOptionalCapabilityUnavailable(e)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Connection refused",
            "Failed to send message",
            "Read timed out"
    })
    void isOptionalCapabilityUnavailable_doesNotTreatTransportErrorsAsOptional(String message) {
        assertThat(McpCapabilityReader.isOptionalCapabilityUnavailable(new RuntimeException(message))).isFalse();
    }

    @Test
    void isLikelyTransportFailure_recognizesNetworkErrors() {
        assertThat(McpCapabilityReader.isLikelyTransportFailure(new RuntimeException("Connection refused"))).isTrue();
        assertThat(McpCapabilityReader.isLikelyTransportFailure(new RuntimeException("Method not found"))).isFalse();
    }

    @Test
    void isLikelyTransportFailure_recognizesSslHandshakeErrors() {
        assertThat(McpCapabilityReader.isLikelyTransportFailure(
                new RuntimeException("javax.net.ssl.SSLHandshakeException: Remote host terminated the handshake")))
                .isTrue();
    }
}
