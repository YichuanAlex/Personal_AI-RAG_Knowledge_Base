package com.winning.ihs.agentrt.tools.shell;

import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * BashTool 严格测试 — 执行、超时、大输出、workdir、参数校验。
 */
class BashToolTest {

    private BashTool bashTool;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        bashTool = new BashTool();
    }

    private Map<String, Object> bash(String command) {
        return bashTool.execute(command, null, null);
    }

    @Nested
    class BasicExecution {

        @Test
        void basicEchoCommand() {
            Map<String, Object> result = bash("echo 'test'");
            assertThat(result.get("exitCode")).isEqualTo(0);
            assertThat((String) result.get("stdout")).contains("test");
        }

        @Test
        void returnsStderrOnError() {
            Map<String, Object> result = bash("ls /nonexistent_dir_xyz");
            assertThat(result.get("exitCode")).isNotEqualTo(0);
            assertThat((String) result.get("stderr")).isNotEmpty();
        }

        @Test
        void rejectsBlankCommand() {
            Map<String, Object> result = bashTool.execute("  ", null, null);
            assertThat(result).containsEntry("exitCode", -1);
            assertThat(String.valueOf(result.get("stderr"))).contains("Command is required");
        }
    }

    @Nested
    class TimeoutBehavior {

        @Test
        void timesOutAfterSpecifiedSeconds() {
            Map<String, Object> result = bashTool.execute("sleep 60", 2, null);
            assertThat(result.get("exitCode")).isEqualTo(-1);
            assertThat((String) result.get("stderr")).contains("timed out");
        }

        @Test
        void completesWithinTimeout() {
            Map<String, Object> result = bashTool.execute("echo quick", 30, null);
            assertThat(result.get("exitCode")).isEqualTo(0);
            assertThat((String) result.get("stdout")).contains("quick");
        }
    }

    @Nested
    class Workdir {

        @Test
        void runsInSpecifiedWorkdir() throws Exception {
            Path sub = tempDir.resolve("subdir");
            Files.createDirectories(sub);
            Files.writeString(sub.resolve("marker.txt"), "ok");

            Map<String, Object> result = bashTool.execute("pwd && ls marker.txt", null, sub.toString());
            assertThat(result).containsEntry("exitCode", 0);
            assertThat(String.valueOf(result.get("stdout"))).contains("marker.txt");
            assertThat(String.valueOf(result.get("stdout"))).contains(sub.toString());
        }

        @Test
        void rejectsInvalidWorkdir() {
            Map<String, Object> result = bashTool.execute("echo hi", null, tempDir.resolve("missing").toString());
            assertThat(result).containsEntry("exitCode", -1);
            assertThat(String.valueOf(result.get("stderr"))).contains("Invalid workdir");
        }
    }

    @Nested
    class MultiCommandExecution {

        @Test
        void executesChainedCommands() {
            Map<String, Object> result = bash("echo foo && echo bar");
            assertThat(result.get("exitCode")).isEqualTo(0);
            assertThat((String) result.get("stdout")).contains("foo");
            assertThat((String) result.get("stdout")).contains("bar");
        }

        @Test
        void capturesExitCodeFromFailedCommand() {
            Map<String, Object> result = bash("false");
            assertThat(result.get("exitCode")).isNotEqualTo(0);
        }
    }

    @Nested
    class OutputHandling {

        @Test
        void capturesLargeOutput() {
            Map<String, Object> result = bash("seq 1 100");
            assertThat(result.get("exitCode")).isEqualTo(0);
            assertThat((String) result.get("stdout")).contains("1");
            assertThat((String) result.get("stdout")).contains("100");
        }

        @Test
        void drainsLargeStdoutBeforeWaitingForProcessExit() {
            Map<String, Object> result = bashTool.execute(
                    "for i in {1..20000}; do printf '0123456789abcdef0123456789abcdef\\n'; done; printf DONE",
                    120, null);

            assertThat(result).containsEntry("exitCode", 0);
            assertThat(String.valueOf(result.get("stdout"))).contains("DONE");
            assertThat(String.valueOf(result.get("stderr"))).isEmpty();
        }

        @Test
        void drainsLargeStderrWithoutBlocking() {
            Map<String, Object> result = bashTool.execute(
                    "for i in {1..5000}; do echo err$i 1>&2; done; echo ok",
                    120, null);

            assertThat(result).containsEntry("exitCode", 0);
            assertThat(String.valueOf(result.get("stdout"))).contains("ok");
            assertThat(String.valueOf(result.get("stderr"))).contains("err5000");
        }

        @Test
        void handlesEmptyOutput() {
            Map<String, Object> result = bash("true");
            assertThat(result.get("exitCode")).isEqualTo(0);
            assertThat((String) result.get("stdout")).isEmpty();
        }

        @Test
        void truncatesStdoutBeyondCap() {
            int bytes = BashTool.MAX_OUTPUT_BYTES + 4096;
            Map<String, Object> result = bashTool.execute(
                    "python3 -c \"import sys; sys.stdout.buffer.write(b'x' * " + bytes + ")\"",
                    120, null);

            assertThat(result).containsEntry("exitCode", 0);
            String stdout = String.valueOf(result.get("stdout"));
            assertThat(stdout).contains("output truncated at " + BashTool.MAX_OUTPUT_BYTES);
        }
    }

    @Nested
    class Concurrency {

        @Test
        void manyParallelCommandsDoNotDeadlockOrLeak() throws Exception {
            int n = 64;
            java.util.concurrent.ExecutorService pool =
                    java.util.concurrent.Executors.newFixedThreadPool(16);
            try {
                java.util.List<java.util.concurrent.Future<Map<String, Object>>> futures =
                        new java.util.ArrayList<>();
                for (int i = 0; i < n; i++) {
                    int idx = i;
                    futures.add(pool.submit(() -> bashTool.execute("echo line" + idx, 30, null)));
                }
                int ok = 0;
                for (java.util.concurrent.Future<Map<String, Object>> f : futures) {
                    Map<String, Object> r = f.get(60, java.util.concurrent.TimeUnit.SECONDS);
                    if (Integer.valueOf(0).equals(r.get("exitCode"))) ok++;
                }
                assertThat(ok).isEqualTo(n);
            } finally {
                pool.shutdownNow();
            }
        }
    }

    @Nested
    class ShellStateIsolation {

        @Test
        void workdirDoesNotPersistAcrossCalls() throws Exception {
            Path sub = tempDir.resolve("once");
            Files.createDirectories(sub);

            Map<String, Object> first = bashTool.execute("touch marker.txt", null, sub.toString());
            Map<String, Object> second = bashTool.execute(
                    "test -f marker.txt && echo exists || echo missing", null, null);

            assertThat(first).containsEntry("exitCode", 0);
            assertThat(String.valueOf(second.get("stdout"))).contains("missing");
        }
    }

    @Nested
    class ToolDefinition {

        @Test
        void defineReturnsToolInfoWithWorkdirAndTimeout() {
            ToolInfo info = BashTool.define();
            assertThat(info.getId()).isEqualTo("bash");
            assertThat(info.getDescription()).contains("shell command");
            assertThat(info.getParameters()).contains("command");
            assertThat(info.getParameters()).contains("workdir");
            assertThat(info.getParameters()).contains("timeout");
            assertThat(info.getParameters()).contains("120");
        }

        @Test
        void promptMentionsSecondsNotMilliseconds() {
            assertThat(BashTool.prompt()).contains("120");
            assertThat(BashTool.prompt()).doesNotContain("120000");
        }
        @Test
        void promptDoesNotClaimPersistentShell() {
            assertThat(BashTool.prompt()).doesNotContain("persistent shell");
            assertThat(BashTool.prompt()).doesNotContain("持久 shell");
        }
    }
}
