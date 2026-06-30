package com.winning.ihs.agentrt.tools.file;

import org.junit.jupiter.api.*;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/tool/grep.test.ts 1:1.
 */
class GrepToolTest {

    private GrepTool grepTool;

    @TempDir
    Path tempDir;

    @BeforeAll
    static void setupRg() {
        RipgrepTestSupport.setupRg();
    }

    @AfterAll
    static void teardownRg() {
        RipgrepTestSupport.teardown();
    }

    @BeforeEach
    void setUp() {
        grepTool = new GrepTool();
    }

    @Nested
    class BasicSearch {

        @Test
        void basicSearchInDirectory() throws IOException {
            Path srcDir = tempDir.resolve("src");
            Files.createDirectories(srcDir);
            Files.writeString(srcDir.resolve("TestFile.java"),
                    "public class TestFile {\n  export void run() {}\n}\n", StandardCharsets.UTF_8);

            Map<String, Object> result = grepTool.grep("export", srcDir.toString(), "*.java");

            assertThat(result).doesNotContainKey("error");
            String output = (String) result.get("output");
            assertThat(output).contains("Found").contains("export");
        }

        @Test
        void noMatchesReturnsCorrectOutput() throws IOException {
            Path testFile = tempDir.resolve("test.txt");
            Files.writeString(testFile, "hello world", StandardCharsets.UTF_8);

            Map<String, Object> result = grepTool.grep("xyznonexistentpatternxyz123", tempDir.toString(), null);

            assertThat(result).doesNotContainKey("error");
            String output = (String) result.get("output");
            assertThat(output).isEqualTo("No files found");
        }

        @Test
        void searchInSingleFile() throws IOException {
            Path testFile = tempDir.resolve("test.txt");
            Files.writeString(testFile, "line1\nline2\nline3", StandardCharsets.UTF_8);

            Map<String, Object> result = grepTool.grep("line2", testFile.toString(), null);

            assertThat(result).doesNotContainKey("error");
            String output = (String) result.get("output");
            assertThat(output).contains(testFile.toString()).contains("Line 2: line2");
        }

        @Test
        void includeMatchesByRelativePath() throws IOException {
            Path srcDir = tempDir.resolve("src");
            Path subDir = srcDir.resolve("sub");
            Files.createDirectories(subDir);
            Files.writeString(srcDir.resolve("root.txt"), "match", StandardCharsets.UTF_8);
            Files.writeString(subDir.resolve("child.txt"), "match", StandardCharsets.UTF_8);

            Map<String, Object> result = grepTool.grep("match", tempDir.toString(), "src/root.txt");

            assertThat(result).doesNotContainKey("error");
            String output = (String) result.get("output");
            assertThat(output).contains("root.txt");
            assertThat(output).doesNotContain("child.txt");
        }
    }

    @Nested
    class OutputStructure {

        @Test
        void returnsTitleOutputMetadataStructure() throws IOException {
            Path testFile = tempDir.resolve("test.txt");
            Files.writeString(testFile, "hello world", StandardCharsets.UTF_8);

            Map<String, Object> result = grepTool.grep("hello", testFile.toString(), null);

            assertThat(result).containsKeys("title", "output", "metadata");
            @SuppressWarnings("unchecked")
            Map<String, Object> metadata = (Map<String, Object>) result.get("metadata");
            assertThat(metadata).containsKeys("matches", "truncated");
        }
    }

    @Nested
    class LargeFileSkip {

        @Test
        void skipsOversizedFileAndStillFindsSmallMatches() throws IOException {
            Path small = tempDir.resolve("small.txt");
            Path large = tempDir.resolve("large.txt");
            Files.writeString(small, "needle\n", StandardCharsets.UTF_8);
            byte[] padding = new byte[(int) FsToolLimits.MAX_GREP_FILE_BYTES + 1024];
            java.util.Arrays.fill(padding, (byte) 'x');
            Files.write(large, padding);

            Map<String, Object> result = grepTool.grep("needle", tempDir.toString(), null);

            assertThat(result).doesNotContainKey("error");
            String output = String.valueOf(result.get("output"));
            assertThat(output).contains("needle");
            // 大文件被 --max-filesize 跳过，不参与搜索：只命中 small.txt 一处
            @SuppressWarnings("unchecked")
            Map<String, Object> metadata = (Map<String, Object>) result.get("metadata");
            assertThat(metadata.get("matches")).isEqualTo(1);
            // 大文件内容（全 x）不应出现在输出
            assertThat(output).doesNotContain("xxxxx");
        }
    }

    @Nested
    class IncludeMultiExtensions {

        @Test
        void commaMultiIncludeMatchesAllExtensions() throws IOException {
            // 核心 bug 修复验证：逗号形式 include 必须命中 md/txt/csv 三种
            Files.writeString(tempDir.resolve("a.md"), "needle", StandardCharsets.UTF_8);
            Files.writeString(tempDir.resolve("b.txt"), "needle", StandardCharsets.UTF_8);
            Files.writeString(tempDir.resolve("c.csv"), "needle", StandardCharsets.UTF_8);
            Files.writeString(tempDir.resolve("d.log"), "needle", StandardCharsets.UTF_8);

            Map<String, Object> result = grepTool.grep("needle", tempDir.toString(), "*.md,*.txt,*.csv");

            assertThat(result).doesNotContainKey("error");
            String output = String.valueOf(result.get("output"));
            assertThat(output).contains("a.md", "b.txt", "c.csv");
            assertThat(output).doesNotContain("d.log");
        }

        @Test
        void excludesGitNodeModulesAndObsidianDirs() throws IOException {
            Files.writeString(tempDir.resolve("ok.md"), "needle", StandardCharsets.UTF_8);
            Files.createDirectories(tempDir.resolve(".git"));
            Files.writeString(tempDir.resolve(".git/secret.md"), "needle", StandardCharsets.UTF_8);
            Files.createDirectories(tempDir.resolve("node_modules"));
            Files.writeString(tempDir.resolve("node_modules/pkg.md"), "needle", StandardCharsets.UTF_8);
            Files.createDirectories(tempDir.resolve(".obsidian"));
            Files.writeString(tempDir.resolve(".obsidian/config.md"), "needle", StandardCharsets.UTF_8);

            Map<String, Object> result = grepTool.grep("needle", tempDir.toString(), null);

            assertThat(result).doesNotContainKey("error");
            String output = String.valueOf(result.get("output"));
            assertThat(output).contains("ok.md");
            assertThat(output).doesNotContain(".git/secret.md", "node_modules/pkg.md", ".obsidian/config.md");
        }
    }

    @Nested
    class ToolDefinition {

        @Test
        void defineReturnsToolInfo() {
            ToolInfo info = GrepTool.define();
            assertThat(info.getId()).isEqualTo("grep");
            assertThat(info.getDescription()).contains("pattern");
            assertThat(info.getParameters()).contains("pattern");
        }
    }
}