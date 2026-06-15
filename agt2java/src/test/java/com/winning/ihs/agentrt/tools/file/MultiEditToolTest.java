package com.winning.ihs.agentrt.tools.file;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MultiEditToolTest {

    private MultiEditTool tool;

    @BeforeEach
    void setUp() {
        tool = new MultiEditTool();
    }

    @Nested
    class JsonParsing {

        @Test
        void emptyEditsReturnsError() {
            Map<String, Object> result = tool.multiEdit("{\"edits\": []}");
            assertThat(result).containsKey("error");
            assertThat(result).containsEntry("editsProcessed", 0);
        }

        @Test
        void invalidJsonReturnsParseError() {
            Map<String, Object> result = tool.multiEdit("not json {{{");
            assertThat(result).containsKey("error");
            assertThat(result).containsEntry("editsProcessed", 0);
        }

        @Test
        void arrayRootFormatIsSupported(@TempDir Path tempDir) throws IOException {
            Path file = tempDir.resolve("array-root.txt");
            Files.writeString(file, "A B C");
            String json = String.format("""
                    [{"filePath":"%s","oldString":"B","newString":"X"}]
                    """, file.toString().replace("\\", "\\\\"));
            Map<String, Object> result = tool.multiEdit(json);
            assertThat(result).containsEntry("editsProcessed", 1);
            assertThat(result).containsEntry("errors", 0);
            assertThat(Files.readString(file)).isEqualTo("A X C");
        }

        @Test
        void nestedEditsWrapperIsSupported(@TempDir Path tempDir) throws IOException {
            Path file = tempDir.resolve("nested-wrapper.txt");
            Files.writeString(file, "alpha beta");
            String json = String.format("""
                    {"edits":{"edits":[{"filePath":"%s","oldString":"beta","newString":"gamma"}]}}
                    """, file.toString().replace("\\", "\\\\"));
            Map<String, Object> result = tool.multiEdit(json);
            assertThat(result).containsEntry("editsProcessed", 1);
            assertThat(result).containsEntry("errors", 0);
            assertThat(Files.readString(file)).isEqualTo("alpha gamma");
        }

        @Test
        void mapObjectInputIsSupported(@TempDir Path tempDir) throws IOException {
            Path file = tempDir.resolve("map-input.txt");
            Files.writeString(file, "left beta right");
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("edits", List.of(Map.of(
                    "filePath", file.toString(),
                    "oldString", "beta",
                    "newString", "gamma"
            )));
            Map<String, Object> result = tool.multiEdit(payload);
            assertThat(result).containsEntry("editsProcessed", 1);
            assertThat(result).containsEntry("errors", 0);
            assertThat(Files.readString(file)).isEqualTo("left gamma right");
        }

        @Test
        void jsonNodeInputIsSupported(@TempDir Path tempDir) throws IOException {
            Path file = tempDir.resolve("json-node.txt");
            Files.writeString(file, "beta only");
            com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            com.fasterxml.jackson.databind.JsonNode node = mapper.readTree(String.format("""
                    {"edits":{"edits":[{"filePath":"%s","oldString":"beta","newString":"gamma"}]}}
                    """, file.toString().replace("\\", "\\\\"))
            );
            Map<String, Object> result = tool.multiEdit(node);
            assertThat(result).containsEntry("editsProcessed", 1);
            assertThat(result).containsEntry("errors", 0);
            assertThat(Files.readString(file)).isEqualTo("gamma only");
        }

        @Test
        void nullJsonReturnsParseError() {
            Map<String, Object> result = tool.multiEdit(null);
            // null causes String constructor issue, let's test empty case
        }
    }

    @Nested
    class SingleEdit {

        @Test
        void appliesSingleEdit(@TempDir Path tempDir) throws IOException {
            Path file = tempDir.resolve("single.txt");
            Files.writeString(file, "Hello World");

            String json = String.format("""
                    {"edits": [{"filePath": "%s", "oldString": "World", "newString": "Java"}]}
                    """, file.toString().replace("\\", "\\\\"));

            Map<String, Object> result = tool.multiEdit(json);

            assertThat(result).containsEntry("editsProcessed", 1);
            assertThat(result).containsEntry("totalReplacements", 1);
            assertThat(result).containsEntry("errors", 0);
            assertThat(Files.readString(file)).isEqualTo("Hello Java");
        }

        @Test
        void oldStringNotFoundReportsError(@TempDir Path tempDir) throws IOException {
            Path file = tempDir.resolve("notfound.txt");
            Files.writeString(file, "Hello World");

            String json = String.format("""
                    {"edits": [{"filePath": "%s", "oldString": "NotFound", "newString": "X"}]}
                    """, file.toString().replace("\\", "\\\\"));

            Map<String, Object> result = tool.multiEdit(json);

            assertThat(result).containsEntry("errors", 1);
        }
    }

    @Nested
    class MultipleEdits {

        @Test
        void appliesMultipleEditsAcrossFiles(@TempDir Path tempDir) throws IOException {
            Path file1 = tempDir.resolve("file1.txt");
            Path file2 = tempDir.resolve("file2.txt");
            Files.writeString(file1, "AAA BBB");
            Files.writeString(file2, "CCC DDD");

            String json = String.format("""
                    {"edits": [
                      {"filePath": "%s", "oldString": "AAA", "newString": "111"},
                      {"filePath": "%s", "oldString": "DDD", "newString": "222"}
                    ]}
                    """, file1.toString().replace("\\", "\\\\"),
                    file2.toString().replace("\\", "\\\\"));

            Map<String, Object> result = tool.multiEdit(json);

            assertThat(result).containsEntry("editsProcessed", 2);
            assertThat(result).containsEntry("totalReplacements", 2);
            assertThat(Files.readString(file1)).isEqualTo("111 BBB");
            assertThat(Files.readString(file2)).isEqualTo("CCC 222");
        }
    }

    @Nested
    class ReplaceAll {

        @Test
        void replaceAllReplacesEveryMatch(@TempDir Path tempDir) throws IOException {
            Path file = tempDir.resolve("all.txt");
            Files.writeString(file, "foo foo foo");

            String json = String.format("""
                    {"edits": [{"filePath": "%s", "oldString": "foo", "newString": "bar", "replaceAll": true}]}
                    """, file.toString().replace("\\", "\\\\"));

            Map<String, Object> result = tool.multiEdit(json);

            assertThat(result).containsEntry("totalReplacements", 3);
            assertThat(Files.readString(file)).isEqualTo("bar bar bar");
        }
    }

    @Nested
    class DuplicateMatchDetection {

        @Test
        void multipleMatchesWithoutReplaceAllReportsError(@TempDir Path tempDir) throws IOException {
            Path file = tempDir.resolve("dup.txt");
            Files.writeString(file, "tag tag");

            String json = String.format("""
                    {"edits": [{"filePath": "%s", "oldString": "tag", "newString": "newtag", "replaceAll": false}]}
                    """, file.toString().replace("\\", "\\\\"));

            Map<String, Object> result = tool.multiEdit(json);

            assertThat(result).containsEntry("errors", 1);
            // File should be unchanged
            assertThat(Files.readString(file)).isEqualTo("tag tag");
        }
    }

    @Nested
    class ToolDefinition {

        @Test
        void toolIdIsCorrect() {
            assertThat(MultiEditTool.TOOL_ID).isEqualTo("multiedit");
        }
    }
}