package com.winning.ihs.agentrt.core.mcpsdk;

import org.junit.jupiter.api.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
    * McpTimeoutException 单元测试 — 覆盖构造、字段访问、消息格式
 */
class McpTimeoutExceptionTest {

    @Nested
    @DisplayName("构造函数")
    class Constructor {

        @Test
        @DisplayName("正确保存 serverName、toolName、timeoutMs")
        void fieldsAreStored() {
            McpTimeoutException ex = new McpTimeoutException("my-server", "read_file", 5000);

            assertThat(ex.getServerName()).isEqualTo("my-server");
            assertThat(ex.getToolName()).isEqualTo("read_file");
            assertThat(ex.getTimeoutMs()).isEqualTo(5000);
        }

        @Test
        @DisplayName("消息包含 server、tool、timeout 信息")
        void messageContainsAllFields() {
            McpTimeoutException ex = new McpTimeoutException("mcp-fs", "grep", 3000);

            assertThat(ex.getMessage())
                    .contains("mcp-fs")
                    .contains("grep")
                    .contains("3000ms");
        }

        @Test
        @DisplayName("继承 RuntimeException")
        void isRuntimeException() {
            McpTimeoutException ex = new McpTimeoutException("s", "t", 100);
            assertThat(ex).isInstanceOf(RuntimeException.class);
        }

        @Test
        @DisplayName("timeoutMs 为 0 时也能正常构造")
        void zeroTimeout() {
            McpTimeoutException ex = new McpTimeoutException("s", "t", 0);
            assertThat(ex.getTimeoutMs()).isEqualTo(0);
            assertThat(ex.getMessage()).contains("0ms");
        }

        @Test
        @DisplayName("null server/tool 不抛异常")
        void nullFields() {
            McpTimeoutException ex = new McpTimeoutException(null, null, 100);
            assertThat(ex.getServerName()).isNull();
            assertThat(ex.getToolName()).isNull();
            assertThat(ex.getMessage()).contains("null");
        }
    }
}
