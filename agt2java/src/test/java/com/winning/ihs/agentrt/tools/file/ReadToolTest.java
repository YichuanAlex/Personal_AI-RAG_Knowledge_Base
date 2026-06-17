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
 * Mirrors TS test/tool/read.test.ts 1:1.
 *
 * Tests ReadTool.read() method for file reading, truncation, and path permissions.
 */
class ReadToolTest {

    private ReadTool readTool;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        readTool = new ReadTool();
    }

    @Nested
    class BasicRead {

        @Test
        void readsFileContent() throws IOException {
            Path testFile = tempDir.resolve("test.txt");
            Files.writeString(testFile, "hello world", StandardCharsets.UTF_8);

            Map<String, Object> result = readTool.read(testFile.toString(), null);
            assertThat(result.get("content")).isNotNull();
            assertThat((String) result.get("content")).contains("hello world");
            assertThat(result.get("path")).isEqualTo(testFile.toString());
        }

        @Test
        void readsFileInSubdirectory() throws IOException {
            Path subdir = tempDir.resolve("subdir");
            Files.createDirectories(subdir);
            Path testFile = subdir.resolve("test.txt");
            Files.writeString(testFile, "nested content", StandardCharsets.UTF_8);

            Map<String, Object> result = readTool.read(testFile.toString(), null);
            assertThat((String) result.get("content")).contains("nested content");
        }

        @Test
        void returnsErrorForNonExistentFile() {
            Map<String, Object> result = readTool.read(tempDir.resolve("nonexistent.txt").toString(), null);
            assertThat(result.get("error")).isNotNull();
            assertThat((String) result.get("error")).contains("Not a file");
        }

        @Test
        void rejectsBlankPath() {
            Map<String, Object> result = readTool.read("", null);
            assertThat(result).containsEntry("error", "Path is required");
        }
    }

    @Nested
    class Truncation {

        @Test
        void truncatesLargeFileByBytes() throws IOException {
            Path largeFile = tempDir.resolve("large.json");
            String repeated = "x".repeat(20000);
            Files.writeString(largeFile, repeated, StandardCharsets.UTF_8);

            Map<String, Object> result = readTool.read(largeFile.toString(), 5000);
            assertThat(result.get("truncated")).isEqualTo(true);
            assertThat((String) result.get("content")).contains("truncated");
        }

        @Test
        void doesNotTruncateSmallFile() throws IOException {
            Path smallFile = tempDir.resolve("small.txt");
            Files.writeString(smallFile, "hello world", StandardCharsets.UTF_8);

            Map<String, Object> result = readTool.read(smallFile.toString(), null);
            assertThat(result.get("truncated")).isEqualTo(false);
            assertThat((String) result.get("content")).contains("hello world");
        }

        @Test
        void truncatesWithCustomMaxChars() throws IOException {
            Path mediumFile = tempDir.resolve("medium.txt");
            String content = "a".repeat(500);
            Files.writeString(mediumFile, content, StandardCharsets.UTF_8);

            Map<String, Object> result = readTool.read(mediumFile.toString(), 100);
            assertThat(result.get("truncated")).isEqualTo(true);
            assertThat((String) result.get("content")).contains("truncated");
            assertThat(((String) result.get("content")).length()).isLessThanOrEqualTo(120);
        }
    }

    @Nested
    class EnvFilePermissions {

        @Test
        void readsDotEnvFile() throws IOException {
            Path envFile = tempDir.resolve(".env");
            Files.writeString(envFile, "SECRET=value", StandardCharsets.UTF_8);

            Map<String, Object> result = readTool.read(envFile.toString(), null);
            assertThat((String) result.get("content")).contains("SECRET=value");
        }

        @Test
        void readsDotEnvExampleFile() throws IOException {
            Path envExample = tempDir.resolve(".env.example");
            Files.writeString(envExample, "EXAMPLE=value", StandardCharsets.UTF_8);

            Map<String, Object> result = readTool.read(envExample.toString(), null);
            assertThat((String) result.get("content")).contains("EXAMPLE=value");
        }
    }

    @Nested
    class ToolDefinition {

        @Test
        void defineReturnsToolInfo() {
            ToolInfo info = ReadTool.define();
            assertThat(info.getId()).isEqualTo("read");
            assertThat(info.getDescription()).contains("file content");
            assertThat(info.getParameters()).contains("path");
        }
    }
}