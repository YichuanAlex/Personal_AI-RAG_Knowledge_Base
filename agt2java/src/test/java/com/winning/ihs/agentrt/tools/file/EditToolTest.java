package com.winning.ihs.agentrt.tools.file;

import org.junit.jupiter.api.*;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class EditToolTest {

    private EditTool tool;

    @BeforeEach
    void setUp() {
        tool = new EditTool();
    }

    @Nested
    class SingleReplacement {

        @Test
        void replacesFirstOccurrence(@TempDir Path tempDir) throws IOException {
            Path file = tempDir.resolve("edit.txt");
            Files.writeString(file, "Hello World");

            Map<String, Object> result = tool.edit(file.toString(), "World", "Java", false);

            assertThat(result).containsEntry("replacements", 1);
            assertThat(Files.readString(file)).isEqualTo("Hello Java");
        }

        @Test
        void onlyReplacesFirstWhenMultiplePresent(@TempDir Path tempDir) throws IOException {
            Path file = tempDir.resolve("multi.txt");
            Files.writeString(file, "foo bar foo bar foo");

            tool.edit(file.toString(), "foo", "qux", false);

            assertThat(Files.readString(file)).isEqualTo("qux bar foo bar foo");
        }
    }

    @Nested
    class ReplaceAll {

        @Test
        void replacesAllOccurrences(@TempDir Path tempDir) throws IOException {
            Path file = tempDir.resolve("all.txt");
            Files.writeString(file, "foo bar foo bar foo");

            Map<String, Object> result = tool.edit(file.toString(), "foo", "qux", true);

            assertThat(result).containsEntry("replacements", 3);
            assertThat(Files.readString(file)).isEqualTo("qux bar qux bar qux");
        }

        @Test
        void replaceAllWithSingleOccurrence(@TempDir Path tempDir) throws IOException {
            Path file = tempDir.resolve("single_all.txt");
            Files.writeString(file, "only one match here");

            Map<String, Object> result = tool.edit(file.toString(), "match", "found", true);

            assertThat(result).containsEntry("replacements", 1);
            assertThat(Files.readString(file)).isEqualTo("only one found here");
        }

        @Test
        void replaceAllWithNullFlagDefaultsToSingle(@TempDir Path tempDir) throws IOException {
            Path file = tempDir.resolve("null_flag.txt");
            Files.writeString(file, "foo bar foo");

            tool.edit(file.toString(), "foo", "qux", null);

            // null replaceAll → single replacement
            assertThat(Files.readString(file)).isEqualTo("qux bar foo");
        }
    }

    @Nested
    class ErrorHandling {

        @Test
        void oldStringNotFoundReturnsError(@TempDir Path tempDir) throws IOException {
            Path file = tempDir.resolve("notfound.txt");
            Files.writeString(file, "Hello World");

            Map<String, Object> result = tool.edit(file.toString(), "NotFound", "X", false);
            assertThat(result).containsKey("error");
            assertThat((String) result.get("error")).contains("not found");
        }

        @Test
        void fileNotFoundReturnsError() {
            Map<String, Object> result = tool.edit("/nonexistent_edit_file.txt", "a", "b", false);
            assertThat(result).containsKey("error");
        }
    }

    @Nested
    class ToolDefinition {

        @Test
        void defineReturnsCorrectId() {
            com.winning.ihs.agentrt.tools.base.ToolInfo info = EditTool.define();
            assertThat(info.getId()).isEqualTo("edit");
        }

        @Test
        void requiredParametersIncludePathOldStringNewString() {
            com.winning.ihs.agentrt.tools.base.ToolInfo info = EditTool.define();
            assertThat(info.getParameters()).contains("\"path\"");
            assertThat(info.getParameters()).contains("\"old_string\"");
            assertThat(info.getParameters()).contains("\"new_string\"");
        }
    }
}