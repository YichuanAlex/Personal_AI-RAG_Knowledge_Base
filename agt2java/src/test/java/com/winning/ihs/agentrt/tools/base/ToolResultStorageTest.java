package com.winning.ihs.agentrt.tools.base;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.storage.ToolResultStorage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ToolResultStorage 单元测试 — 验证 claude-code 风格的持久化+预览机制。
 *
 * <p>对应 TruncationTest.java 的测试风格（JUnit5 + AssertJ + @Nested）。</p>
 */
class ToolResultStorageTest {

    @BeforeEach
    void resetCachedDir() {
        ToolResultStorage.reset();
    }

    @Nested
    class MaybePersist {

        @Test
        void returnsContentUnchangedWhenUnderThreshold() {
            String content = "short tool result";
            ToolResultStorage.PersistResult result =
                    ToolResultStorage.maybePersist("test_tool", content);

            assertThat(result.isPersisted()).isFalse();
            assertThat(result.getContent()).isEqualTo(content);
            assertThat(result.getOutputPath()).isNull();
            assertThat(result.getTotalChars()).isEqualTo(content.length());
            assertThat(result.getTotalLines()).isEqualTo(1);
        }

        @Test
        void returnsContentUnchangedWhenExactlyAtThreshold() {
            // 刚好等于阈值时不应触发持久化（条件是 > MAX_PERSIST_CHARS）
            String content = "x".repeat(ToolResultStorage.MAX_PERSIST_CHARS);
            ToolResultStorage.PersistResult result =
                    ToolResultStorage.maybePersist("test_tool", content);

            assertThat(result.isPersisted()).isFalse();
            assertThat(result.getContent()).isEqualTo(content);
        }

        @Test
        void persistsToDiskWhenOverThreshold() throws IOException {
            String content = generateLargeContent(60_000);
            ToolResultStorage.PersistResult result =
                    ToolResultStorage.maybePersist("large_tool", content);

            try {
                assertThat(result.isPersisted()).isTrue();
                assertThat(result.getOutputPath()).isNotNull();
                assertThat(result.getOutputPath()).startsWith(ToolResultStorage.getDir());

                // 验证文件实际写入磁盘且包含完整原始内容
                Path filePath = Path.of(result.getOutputPath());
                assertThat(Files.exists(filePath)).isTrue();
                String fileContent = Files.readString(filePath);
                assertThat(fileContent).isEqualTo(content);
            } finally {
                cleanupFile(result.getOutputPath());
            }
        }

        @Test
        void previewContainsHeadAndTail() {
            // 构造有明确头尾的内容
            String head = "HEAD_MARKER_" + "x".repeat(500);
            String middle = "MIDDLE_" + "y".repeat(55_000);
            String tail = "z".repeat(500) + "_TAIL_MARKER";
            String content = head + "\n" + middle + "\n" + tail;

            ToolResultStorage.PersistResult result =
                    ToolResultStorage.maybePersist("test_tool", content);

            try {
                assertThat(result.isPersisted()).isTrue();
                String preview = result.getContent();

                // 预览应包含头部标记
                assertThat(preview).contains("HEAD_MARKER");
                // 预览应包含尾部标记
                assertThat(preview).contains("TAIL_MARKER");
                // 预览应包含省略标记
                assertThat(preview).contains("characters omitted");
            } finally {
                cleanupFile(result.getOutputPath());
            }
        }

        @Test
        void previewContainsFileInfoAndReadGuidance() {
            String content = generateLargeContent(60_000);
            ToolResultStorage.PersistResult result =
                    ToolResultStorage.maybePersist("test_tool", content);

            try {
                String preview = result.getContent();

                // 包含文件路径
                assertThat(preview).contains("Result persisted to:");
                assertThat(preview).contains(result.getOutputPath());

                // 包含总量统计
                assertThat(preview).contains("Total:");
                assertThat(preview).contains("chars");
                assertThat(preview).contains("lines");

                // 包含 LLM 读取引导
                assertThat(preview).contains("Use Read tool with this path to view full content");
            } finally {
                cleanupFile(result.getOutputPath());
            }
        }

        @Test
        void previewIsApproximatelyCorrectSize() {
            String content = generateLargeContent(100_000);
            ToolResultStorage.PersistResult result =
                    ToolResultStorage.maybePersist("test_tool", content);

            try {
                assertThat(result.isPersisted()).isTrue();
                String preview = result.getContent();

                // 预览应该大致在 PREVIEW_CHARS 附近（加上元信息行）
                // 允许一定浮动，因为行边界对齐和元信息附加
                assertThat(preview.length())
                        .isGreaterThan(ToolResultStorage.PREVIEW_CHARS / 2)
                        .isLessThan(ToolResultStorage.PREVIEW_CHARS * 3);
            } finally {
                cleanupFile(result.getOutputPath());
            }
        }

        @Test
        void persistResultHasCorrectTotalCharsAndLines() {
            // 构造精确行数的内容
            String content = IntStream.range(0, 3000)
                    .mapToObj(i -> "line_" + i + "_" + "x".repeat(30))
                    .collect(Collectors.joining("\n"));

            assertThat(content.length()).isGreaterThan(ToolResultStorage.MAX_PERSIST_CHARS);

            ToolResultStorage.PersistResult result =
                    ToolResultStorage.maybePersist("test_tool", content);

            try {
                assertThat(result.isPersisted()).isTrue();
                assertThat(result.getTotalChars()).isEqualTo(content.length());
                assertThat(result.getTotalLines()).isEqualTo(3000);
            } finally {
                cleanupFile(result.getOutputPath());
            }
        }

        @Test
        void handlesNullInput() {
            ToolResultStorage.PersistResult result =
                    ToolResultStorage.maybePersist("test_tool", null);

            assertThat(result.isPersisted()).isFalse();
            assertThat(result.getContent()).isNull();
            assertThat(result.getTotalChars()).isEqualTo(0);
            assertThat(result.getTotalLines()).isEqualTo(0);
        }

        @Test
        void handlesEmptyInput() {
            ToolResultStorage.PersistResult result =
                    ToolResultStorage.maybePersist("test_tool", "");

            assertThat(result.isPersisted()).isFalse();
            assertThat(result.getContent()).isEmpty();
            assertThat(result.getTotalChars()).isEqualTo(0);
        }

        @Test
        void omitsMiddleContentInPreview() {
            // 构造含明确中间标记的大内容，确认中间部分被省略
            String uniqueMiddle = "UNIQUE_MIDDLE_MARKER_SHOULD_NOT_APPEAR_IN_PREVIEW";
            String content = "A".repeat(30_000) + uniqueMiddle + "B".repeat(30_000);

            ToolResultStorage.PersistResult result =
                    ToolResultStorage.maybePersist("test_tool", content);

            try {
                assertThat(result.isPersisted()).isTrue();
                assertThat(result.getContent()).doesNotContain(uniqueMiddle);
            } finally {
                cleanupFile(result.getOutputPath());
            }
        }
    }

    @Nested
    class Constants {

        @Test
        void maxPersistCharsMatchesClaudeCodeDefault() {
            // 对齐 claude-code DEFAULT_MAX_RESULT_SIZE_CHARS = 50,000
            assertThat(ToolResultStorage.MAX_PERSIST_CHARS).isEqualTo(50_000);
        }

        @Test
        void previewCharsMatchesClaudeCodePreview() {
            // 对齐 claude-code 2000 byte preview
            assertThat(ToolResultStorage.PREVIEW_CHARS).isEqualTo(2000);
        }
    }

    @Nested
    class GetDir {

        // 保存原始 rootDir，防止其他测试污染 AgentRTProp.INSTANCE.rootDir
        private String originalRootDir;

        @BeforeEach
        void restoreDefaultRootDir() {
            originalRootDir = AgentRTProp.INSTANCE.getRootDir();
            AgentRTProp.INSTANCE.setRootDir(".run");
            ToolResultStorage.reset();
        }

        @AfterEach
        void restoreOriginalRootDir() {
            AgentRTProp.INSTANCE.setRootDir(originalRootDir);
            ToolResultStorage.reset();
        }

        @Test
        void returnsResolvedOutputDirectory() {
            // RunDirResolver resolves to absolute path from AgentRTProp.INSTANCE
            String dir = ToolResultStorage.getDir();
            assertThat(dir).endsWith(".run/data/tool-output");
            assertThat(Path.of(dir).isAbsolute()).isTrue();
        }
    }

    // ---- 辅助方法 ----

    /**
     * 生成指定字符数的大内容（多行文本）。
     */
    private String generateLargeContent(int targetChars) {
        StringBuilder sb = new StringBuilder();
        int lineNum = 0;
        while (sb.length() < targetChars) {
            sb.append("line_").append(lineNum++).append(": ")
                    .append("data_".repeat(8)).append("\n");
        }
        return sb.toString();
    }

    /**
     * 清理持久化测试文件，避免污染 .run/data/tool-output 目录。
     */
    private void cleanupFile(String outputPath) {
        if (outputPath == null) return;
        try {
            Path path = Path.of(outputPath);
            Files.deleteIfExists(path);
        } catch (IOException e) {
            // 忽略清理失败
        }
    }
}
