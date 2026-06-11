package com.winning.ihs.agentrt.tools.shell;

import org.junit.jupiter.api.*;
import com.winning.ihs.agentrt.tools.base.ToolInfo;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/tool/bash.test.ts 1:1.
 *
 * Tests BashTool.execute method for command execution and timeout behavior.
 * Uses real ProcessBuilder execution (no mocking).
 */
class BashToolTest {

    private BashTool bashTool;

    @BeforeEach
    void setUp() {
        bashTool = new BashTool();
    }

    @Nested
    class BasicExecution {

        @Test
        void basicEchoCommand() {
            Map<String, Object> result = bashTool.execute("echo 'test'", null);
            assertThat(result.get("exitCode")).isEqualTo(0);
            assertThat((String) result.get("stdout")).contains("test");
        }

        @Test
        void returnsStderrOnError() {
            Map<String, Object> result = bashTool.execute("ls /nonexistent_dir_xyz", null);
            assertThat(result.get("exitCode")).isNotEqualTo(0);
            assertThat((String) result.get("stderr")).isNotEmpty();
        }
    }

    @Nested
    class TimeoutBehavior {

        @Test
        void timesOutAfterSpecifiedSeconds() {
            Map<String, Object> result = bashTool.execute("sleep 60", 2);
            assertThat(result.get("exitCode")).isEqualTo(-1);
            assertThat((String) result.get("stderr")).contains("timed out");
        }

        @Test
        void completesWithinTimeout() {
            Map<String, Object> result = bashTool.execute("echo quick", 30);
            assertThat(result.get("exitCode")).isEqualTo(0);
            assertThat((String) result.get("stdout")).contains("quick");
        }
    }

    @Nested
    class MultiCommandExecution {

        @Test
        void executesChainedCommands() {
            Map<String, Object> result = bashTool.execute("echo foo && echo bar", null);
            assertThat(result.get("exitCode")).isEqualTo(0);
            assertThat((String) result.get("stdout")).contains("foo");
            assertThat((String) result.get("stdout")).contains("bar");
        }

        @Test
        void capturesExitCodeFromFailedCommand() {
            Map<String, Object> result = bashTool.execute("false", null);
            assertThat(result.get("exitCode")).isNotEqualTo(0);
        }
    }

    @Nested
    class OutputHandling {

        @Test
        void capturesLargeOutput() {
            Map<String, Object> result = bashTool.execute("seq 1 100", null);
            assertThat(result.get("exitCode")).isEqualTo(0);
            assertThat((String) result.get("stdout")).contains("1");
            assertThat((String) result.get("stdout")).contains("100");
        }

        @Test
        void handlesEmptyOutput() {
            Map<String, Object> result = bashTool.execute("true", null);
            assertThat(result.get("exitCode")).isEqualTo(0);
            assertThat((String) result.get("stdout")).isEmpty();
        }
    }

    @Nested
    class ToolDefinition {

        @Test
        void defineReturnsToolInfo() {
            ToolInfo info = BashTool.define();
            assertThat(info.getId()).isEqualTo("bash");
            assertThat(info.getDescription()).contains("shell command");
            assertThat(info.getParameters()).contains("command");
        }
    }
}