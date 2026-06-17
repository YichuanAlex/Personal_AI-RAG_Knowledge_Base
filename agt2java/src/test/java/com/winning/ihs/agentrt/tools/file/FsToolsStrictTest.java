package com.winning.ihs.agentrt.tools.file;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.chat.service.ChatService;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.AgentRegistry;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceRuntimeBinder;
import com.winning.ihs.agentrt.core.project.InstanceContext;
import com.winning.ihs.agentrt.tools.agent.BatchTool;
import com.winning.ihs.agentrt.tools.base.CallbackInvoke;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * file + shell 工具最严格回归 — 资源上限、参数校验、prompt 一致性、会话 batch 复现。
 */
class FsToolsStrictTest {

    @TempDir
    Path tempDir;

    private ReadTool readTool;
    private WriteTool writeTool;
    private GrepTool grepTool;
    private GlobTool globTool;
    private BatchTool batchTool;

    @BeforeEach
    void setUp() {
        readTool = new ReadTool();
        writeTool = new WriteTool();
        grepTool = new GrepTool();
        globTool = new GlobTool();
        batchTool = new BatchTool();
    }

    @AfterEach
    void tearDown() {
        FsToolLimits.resetWalkFilesLimitForTest();
        RequestCtx.clear();
        InstanceContext.clear();
        ChatService.INSTANCE = null;
    }

    @Nested
    class ReadToolLimits {

        @Test
        void rejectsOversizedFileBeforeLoadingIntoMemory() throws Exception {
            Path big = tempDir.resolve("big.bin");
            byte[] padding = new byte[(int) FsToolLimits.MAX_READ_FILE_BYTES + 512];
            Files.write(big, padding);

            Map<String, Object> result = readTool.read(big.toString(), null);

            assertThat(result).containsKey("error");
            assertThat(String.valueOf(result.get("error"))).contains("File too large");
            assertThat(result).containsKey("size_bytes");
            assertThat(result).doesNotContainKey("content");
        }

        @Test
        void rejectsBlankPath() {
            Map<String, Object> result = readTool.read("  ", null);
            assertThat(result).containsEntry("error", "Path is required");
        }

        @Test
        void rejectsDirectoryPath() throws Exception {
            Path dir = tempDir.resolve("adir");
            Files.createDirectories(dir);
            Map<String, Object> result = readTool.read(dir.toString(), null);
            assertThat(result).containsKey("error");
            assertThat(String.valueOf(result.get("error"))).contains("Not a file");
        }

        @Test
        void negativeMaxCharsDoesNotThrow() throws Exception {
            Path f = tempDir.resolve("n.txt");
            Files.writeString(f, "hello", StandardCharsets.UTF_8);
            Map<String, Object> result = readTool.read(f.toString(), -5);
            assertThat(result).doesNotContainKey("error");
            assertThat(result).containsEntry("truncated", true);
            assertThat(String.valueOf(result.get("content"))).contains("truncated");
        }
    }

    @Nested
    class GrepToolLimits {

        @Test
        void skipsOversizedFileButFindsSmallMatches() throws Exception {
            Path small = tempDir.resolve("small.txt");
            Path large = tempDir.resolve("large.txt");
            Files.writeString(small, "needle\n", StandardCharsets.UTF_8);
            byte[] padding = new byte[(int) FsToolLimits.MAX_GREP_FILE_BYTES + 1024];
            java.util.Arrays.fill(padding, (byte) 'x');
            Files.write(large, padding);

            Map<String, Object> result = grepTool.grep("needle", tempDir.toString(), null);

            assertThat(result).doesNotContainKey("error");
            assertThat(String.valueOf(result.get("output"))).contains("needle");
            assertThat(String.valueOf(result.get("output"))).contains("Some paths were inaccessible and skipped");
        }

        @Test
        void rejectsBlankPattern() {
            Map<String, Object> result = grepTool.grep("  ", tempDir.toString(), null);
            assertThat(result).containsEntry("error", "Pattern is required");
        }

        @Test
        void rejectsInvalidRegexWithoutThrowing() {
            Map<String, Object> result = grepTool.grep("[unterminated", tempDir.toString(), null);
            assertThat(result).containsKey("error");
            assertThat(String.valueOf(result.get("error"))).contains("Invalid regex");
        }
    }

    @Nested
    class GlobToolLimits {

        @Test
        void rejectsBlankPattern() {
            Map<String, Object> result = globTool.glob("", tempDir.toString());
            assertThat(result).containsEntry("error", "Pattern is required");
        }

        @Test
        void reportsWalkTruncationWhenScanLimitExceeded() throws Exception {
            int limit = 12;
            FsToolLimits.setWalkFilesLimitForTest(limit);
            for (int i = 0; i < limit + 3; i++) {
                Files.writeString(tempDir.resolve("f" + i + ".txt"), "x", StandardCharsets.UTF_8);
            }

            Map<String, Object> result = globTool.glob("*.txt", tempDir.toString());

            assertThat(result).doesNotContainKey("error");
            @SuppressWarnings("unchecked")
            Map<String, Object> metadata = (Map<String, Object>) result.get("metadata");
            assertThat(metadata).containsEntry("walkTruncated", true);
            assertThat(String.valueOf(result.get("output"))).contains("Scan stopped after " + limit);
        }
    }

    @Nested
    class WriteToolValidation {

        @Test
        void rejectsBlankPath() {
            Map<String, Object> result = writeTool.write(" ", "data");
            assertThat(result).containsEntry("error", "Path is required");
        }

        @Test
        void rejectsNullContent() {
            Map<String, Object> result = writeTool.write(tempDir.resolve("a.txt").toString(), null);
            assertThat(result).containsEntry("error", "Content is required");
        }
    }

    @Nested
    class PromptConsistency {

        @Test
        void writePromptDoesNotClaimReadIsEnforced() {
            assertThat(WriteTool.prompt()).doesNotContain("will fail if you did not read");
            assertThat(WriteTool.prompt()).doesNotContain("将报错");
        }

        @Test
        void readPromptDocumentsMaxCharsNotLineOffset() {
            assertThat(ReadTool.prompt()).contains("maxChars");
            assertThat(ReadTool.prompt()).contains("Do NOT pass line offset");
        }
    }

    @Nested
    class SessionBatchReplay {

        private static final String WORKSPACE = "/Users/admin/Documents/agentrt/agentrt/agt2java";

        /** prt_ed0dfbec7001UkoQ1VVjqS — 会话真实 5 项 batch read */
        private static final String BATCH_5_READS = """
                {"tool_calls":[{"tool":"read","parameters":{"path":"/Users/admin/Documents/agentrt/agentrt/agt2java/src/main/java/com/winning/ihs/agentrt/chat/loop/ToolCallExecutor.java"}},{"tool":"read","parameters":{"path":"/Users/admin/Documents/agentrt/agentrt/agt2java/src/main/java/com/winning/ihs/agentrt/core/gurad/ToolGuardrail.java"}},{"tool":"read","parameters":{"path":"/Users/admin/Documents/agentrt/agentrt/agt2java/src/main/java/com/winning/ihs/agentrt/core/interact/ResumeWorker.java"}},{"tool":"read","parameters":{"path":"/Users/admin/Documents/agentrt/agentrt/agt2java/src/main/java/com/winning/ihs/agentrt/sess/content/ExecutionIntent.java"}},{"tool":"read","parameters":{"path":"/Users/admin/Documents/agentrt/agentrt/agt2java/src/main/java/com/winning/ihs/agentrt/chat/loop/MainLoopRunner.java"}}]}
                """;

        @BeforeEach
        void bindSession() {
            ChatService chatService = mock(ChatService.class);
            ToolCallback readCallback = new CallbackInvoke(
                    ToolCallbacks.from(new ReadTool())[0], ReadTool.prompt());
            when(chatService.getBuiltinToolCallbacks()).thenReturn(List.of(readCallback));
            ChatService.INSTANCE = chatService;

            RequestCtx.setCurrent("ses_test", "user-1", null);
            InstanceContext.set(WORKSPACE);
            RequestCtx.captureSessionDirectory();
            AgentInfo build = AgentRegistry.get("build");
            DgSpaceRuntimeBinder.bindForAgent(build);
        }

        @Test
        void sessionBatchReadsSucceedWithContent() {
            Assumptions.assumeTrue(Files.isDirectory(Path.of(WORKSPACE)),
                    "workspace not present: " + WORKSPACE);
            Map<String, Object> result = batchTool.batch(BATCH_5_READS);
            assertThat(result).containsEntry("totalCalls", 5);
            assertThat(result).containsEntry("successes", 5);
            assertThat(result).containsEntry("failures", 0);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> results = (List<Map<String, Object>>) result.get("results");
            for (Map<String, Object> item : results) {
                assertThat(String.valueOf(item.get("result"))).doesNotContain("路径不可访问");
                assertThat(String.valueOf(item.get("result"))).contains("\"content\"");
            }
        }
    }
}
