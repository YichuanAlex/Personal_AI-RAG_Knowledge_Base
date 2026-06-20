package com.winning.ihs.agentrt.core.mcpsdk;

import com.winning.ihs.agentrt.core.config.McpConfig;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * McpConfig headers 配置与 {@link McpConnectionManager} 参数校验。
 */
class McpHeadersTest {

    @Nested
    class McpConfigHeaders {

        @Test
        void headersArePassedWhenOAuthEnabled() {
            McpConfig config = new McpConfig();
            config.setType("remote");
            config.setUrl("https://example.com/mcp");
            config.setHeaders(Map.of(
                    "Authorization", "Bearer test-token",
                    "X-Custom-Header", "custom-value"
            ));

            assertThat(config.getHeaders()).containsEntry("Authorization", "Bearer test-token");
            assertThat(config.getHeaders()).containsEntry("X-Custom-Header", "custom-value");
            assertThat(config.getUrl()).isEqualTo("https://example.com/mcp");
            assertThat(config.getType()).isEqualTo("remote");
        }

        @Test
        void headersArePassedWhenOAuthExplicitlyDisabled() {
            McpConfig config = new McpConfig();
            config.setType("remote");
            config.setUrl("https://example.com/mcp");
            config.setHeaders(Map.of("Authorization", "Bearer test-token"));
            config.setOauth(null);

            assertThat(config.getHeaders()).containsEntry("Authorization", "Bearer test-token");
            assertThat(config.getOauth()).isNull();
        }

        @Test
        void noHeadersWhenNotProvided() {
            McpConfig config = new McpConfig();
            config.setType("remote");
            config.setUrl("https://example.com/mcp");

            assertThat(config.getHeaders()).isEmpty();
        }
    }

    @Nested
    class McpConnectionManagerRemoteValidation {

        @Test
        void connectRemoteThrowsWhenUrlIsNull() {
            McpConnectionManager manager = new McpConnectionManager(new ConcurrentHashMap<>());
            McpConfig config = new McpConfig();
            config.setType("remote");
            config.setUrl(null);

            assertThatThrownBy(() -> manager.connectRemote("test-no-url", config))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("requires url");
        }

        @Test
        void connectRemoteThrowsWhenUrlIsEmpty() {
            McpConnectionManager manager = new McpConnectionManager(new ConcurrentHashMap<>());
            McpConfig config = new McpConfig();
            config.setType("remote");
            config.setUrl("");

            assertThatThrownBy(() -> manager.connectRemote("test-empty-url", config))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("requires url");
        }
    }

    @Nested
    class McpConnectionManagerLocalValidation {

        @Test
        void connectLocalThrowsWhenCommandIsEmpty() {
            McpConnectionManager manager = new McpConnectionManager(new ConcurrentHashMap<>());
            McpConfig config = new McpConfig();
            config.setType("local");
            config.setCommand(List.of());

            assertThatThrownBy(() -> manager.connectLocal("test-no-command", config))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("requires command");
        }
    }
}
