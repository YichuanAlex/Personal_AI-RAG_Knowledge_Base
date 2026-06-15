package com.winning.ihs.agentrt.tools.file;

import org.junit.jupiter.api.*;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class WriteToolTest {

    private WriteTool tool;

    @BeforeEach
    void setUp() {
        tool = new WriteTool();
    }

    @Nested
    class FileWrite {

        @Test
        void writesContentToFile(@TempDir Path tempDir) {
            Path file = tempDir.resolve("test.txt");
            Map<String, Object> result = tool.write(file.toString(), "Hello World");

            assertThat(result).containsEntry("path", file.toString());
            assertThat(result).containsEntry("chars_written", 11);
        }

        @Test
        void writtenContentIsCorrect(@TempDir Path tempDir) throws IOException {
            Path file = tempDir.resolve("output.txt");
            tool.write(file.toString(), "Line1\nLine2\nLine3");

            String content = Files.readString(file);
            assertThat(content).isEqualTo("Line1\nLine2\nLine3");
        }

        @Test
        void overwritesExistingFile(@TempDir Path tempDir) throws IOException {
            Path file = tempDir.resolve("overwrite.txt");
            Files.writeString(file, "original");
            tool.write(file.toString(), "updated");

            assertThat(Files.readString(file)).isEqualTo("updated");
        }

        @Test
        void emptyContent(@TempDir Path tempDir) throws IOException {
            Path file = tempDir.resolve("empty.txt");
            Map<String, Object> result = tool.write(file.toString(), "");

            assertThat(result).containsEntry("chars_written", 0);
            assertThat(Files.readString(file)).isEmpty();
        }

        @Test
        void unicodeContent(@TempDir Path tempDir) throws IOException {
            Path file = tempDir.resolve("unicode.txt");
            tool.write(file.toString(), "中文测试 🚀");

            assertThat(Files.readString(file)).isEqualTo("中文测试 🚀");
        }
    }

    @Nested
    class ErrorHandling {

        @Test
        void returnsErrorForInvalidPath() {
            Map<String, Object> result = tool.write("/nonexistent_dir_xyz/file.txt", "content");
            assertThat(result).containsKey("error");
            assertThat((String) result.get("error")).contains("Failed to write");
        }
    }

    @Nested
    class ToolDefinition {

        @Test
        void defineReturnsCorrectId() {
            com.winning.ihs.agentrt.tools.base.ToolInfo info = WriteTool.define();
            assertThat(info.getId()).isEqualTo("write");
            assertThat(info.getDescription()).contains("Write content");
        }

        @Test
        void parametersAreRequired() {
            com.winning.ihs.agentrt.tools.base.ToolInfo info = WriteTool.define();
            assertThat(info.getParameters()).contains("required");
            assertThat(info.getParameters()).contains("\"path\"");
            assertThat(info.getParameters()).contains("\"content\"");
        }
    }
}