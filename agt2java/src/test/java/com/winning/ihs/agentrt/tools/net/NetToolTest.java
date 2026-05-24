package com.winning.ihs.agentrt.tools.net;

import org.junit.jupiter.api.*;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class NetToolTest {

    private NetTool tool;

    @BeforeEach
    void setUp() {
        tool = new NetTool();
    }

    @Nested
    class WebFetch {

        @Test
        void invalidUrlReturnsError() {
            Map<String, Object> result = tool.webFetch("not-a-valid-url-xyz://", null);
            assertThat(result).containsEntry("code", 500);
            assertThat(result).containsKey("message");
        }

        @Test
        void unreachableHostReturnsError() {
            Map<String, Object> result = tool.webFetch("http://localhost:19999/nonexistent", null);
            assertThat(result).containsEntry("code", 500);
        }
    }

}