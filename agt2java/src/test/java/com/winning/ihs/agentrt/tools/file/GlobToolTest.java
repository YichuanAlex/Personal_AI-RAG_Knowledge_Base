package com.winning.ihs.agentrt.tools.file;

import com.winning.ihs.agentrt.core.config.AgentRTPropTestSupport;
import org.junit.jupiter.api.*;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class GlobToolTest {

    private GlobTool tool;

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
        AgentRTPropTestSupport.bindWithDgspaceRoot(tempDir);
        tool = new GlobTool();
    }

    @Nested
    class PatternMatching {

        @Test
        void matchesByRelativePath() throws IOException {
            Files.createFile(tempDir.resolve("Foo.java"));
            Files.createFile(tempDir.resolve("Bar.java"));
            Files.createFile(tempDir.resolve("readme.txt"));

            Map<String, Object> result = tool.glob("*.java", tempDir.toString());

            assertThat(result).doesNotContainKey("error");
            String output = (String) result.get("output");
            assertThat(output).contains("Foo.java").contains("Bar.java");
            assertThat(output).doesNotContain("readme.txt");
            @SuppressWarnings("unchecked")
            Map<String, Object> metadata = (Map<String, Object>) result.get("metadata");
            assertThat(metadata).containsEntry("count", 2);
        }

        @Test
        void findsFilesInSubdirectories() throws IOException {
            Path sub = tempDir.resolve("sub");
            Files.createDirectories(sub);
            Files.createFile(tempDir.resolve("root.txt"));
            Files.createFile(sub.resolve("child.txt"));

            Map<String, Object> result = tool.glob("*.txt", tempDir.toString());

            assertThat(result).doesNotContainKey("error");
            String output = (String) result.get("output");
            assertThat(output).contains("root.txt");
        }

        @Test
        void findsFilesWithDoubleStar() throws IOException {
            Path sub = tempDir.resolve("sub");
            Files.createDirectories(sub);
            Files.createFile(tempDir.resolve("root.txt"));
            Files.createFile(sub.resolve("child.txt"));

            Map<String, Object> result = tool.glob("**/*.txt", tempDir.toString());

            assertThat(result).doesNotContainKey("error");
            String output = (String) result.get("output");
            assertThat(output).contains("child.txt");
        }

        @Test
        void noMatchesReturnsEmpty() {
            Map<String, Object> result = tool.glob("*.xyz", tempDir.toString());

            assertThat(result).doesNotContainKey("error");
            String output = (String) result.get("output");
            assertThat(output).isEqualTo("No files found");
        }

        @Test
        void returnsTitleOutputMetadataStructure() throws IOException {
            Files.createFile(tempDir.resolve("test.txt"));

            Map<String, Object> result = tool.glob("*.txt", tempDir.toString());

            assertThat(result).containsKeys("title", "output", "metadata");
            @SuppressWarnings("unchecked")
            Map<String, Object> metadata = (Map<String, Object>) result.get("metadata");
            assertThat(metadata).containsKeys("count", "truncated");
        }

        @Test
        void rejectFilePath() throws IOException {
            Path file = tempDir.resolve("a.java");
            Files.createFile(file);

            Map<String, Object> result = tool.glob("*.java", file.toString());

            assertThat(result).containsKey("error");
            assertThat((String) result.get("error")).contains("glob path must be a directory");
        }

        @Test
        void defaultsToCurrentDirectoryWhenPathNull() {
            Map<String, Object> result = tool.glob("pom.xml", null);
            assertThat(result).doesNotContainKey("error");
        }

        @Test
        void excludesGitNodeModulesAndObsidianDirs() throws IOException {
            Files.createFile(tempDir.resolve("ok.md"));
            Files.createDirectories(tempDir.resolve(".git"));
            Files.createFile(tempDir.resolve(".git/secret.md"));
            Files.createDirectories(tempDir.resolve("node_modules"));
            Files.createFile(tempDir.resolve("node_modules/pkg.md"));
            Files.createDirectories(tempDir.resolve(".obsidian"));
            Files.createFile(tempDir.resolve(".obsidian/config.md"));

            Map<String, Object> result = tool.glob("*.md", tempDir.toString());

            assertThat(result).doesNotContainKey("error");
            String output = (String) result.get("output");
            assertThat(output).contains("ok.md");
            assertThat(output).doesNotContain(".git/secret.md", "node_modules/pkg.md", ".obsidian/config.md");
        }
    }

    @Nested
    class ToolDefinition {

        @Test
        void defineReturnsCorrectId() {
            com.winning.ihs.agentrt.tools.base.ToolInfo info = GlobTool.define();
            assertThat(info.getId()).isEqualTo("glob");
            assertThat(info.getDescription()).contains("glob pattern");
        }

        @Test
        void patternIsRequired() {
            com.winning.ihs.agentrt.tools.base.ToolInfo info = GlobTool.define();
            assertThat(info.getParameters()).contains("\"pattern\"");
        }
    }
}