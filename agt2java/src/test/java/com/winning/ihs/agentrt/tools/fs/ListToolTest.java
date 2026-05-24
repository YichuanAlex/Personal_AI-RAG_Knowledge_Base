package com.winning.ihs.agentrt.tools.fs;

import org.junit.jupiter.api.*;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ListToolTest {

    private ListTool tool;

    @BeforeEach
    void setUp() {
        tool = new ListTool();
    }

    @Nested
    class DirectoryListing {

        @Test
        void listsFilesAndDirectories(@TempDir Path tempDir) throws IOException {
            Files.createFile(tempDir.resolve("a.txt"));
            Files.createFile(tempDir.resolve("b.txt"));
            Files.createDirectory(tempDir.resolve("subdir"));

            Map<String, Object> result = tool.list(tempDir.toString());

            assertThat(result).containsEntry("count", 3);
            assertThat(result).containsKey("output");
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> files = (List<Map<String, Object>>) result.get("files");
            assertThat(files).hasSize(3);
        }

        @Test
        void directoryEntriesHaveCorrectType(@TempDir Path tempDir) throws IOException {
            Files.createFile(tempDir.resolve("file.txt"));
            Files.createDirectory(tempDir.resolve("dir"));

            Map<String, Object> result = tool.list(tempDir.toString());
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> files = (List<Map<String, Object>>) result.get("files");

            assertThat(files).anyMatch(f -> "directory".equals(f.get("type")));
            assertThat(files).anyMatch(f -> "file".equals(f.get("type")));
        }

        @Test
        void fileEntriesHaveSize(@TempDir Path tempDir) throws IOException {
            Files.writeString(tempDir.resolve("sized.txt"), "12345");

            Map<String, Object> result = tool.list(tempDir.toString());
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> files = (List<Map<String, Object>>) result.get("files");

            assertThat(files.get(0)).containsEntry("size", 5L);
        }

        @Test
        void emptyDirectoryReturnsEmptyList(@TempDir Path tempDir) {
            Map<String, Object> result = tool.list(tempDir.toString());

            assertThat(result).containsEntry("count", 0);
            assertThat(result).containsEntry("output", "目录文件列表:");
        }

        @Test
        void defaultsToCurrentDirectoryWhenPathNull() {
            Map<String, Object> result = tool.list(null);
            assertThat(result).doesNotContainKey("error");
            assertThat((int) result.get("count")).isPositive();
        }

        @Test
        void ignoresDefaultBuildAndDependencyDirectories(@TempDir Path tempDir) throws IOException {
            Files.createDirectory(tempDir.resolve("node_modules"));
            Files.createDirectory(tempDir.resolve(".git"));
            Files.createDirectory(tempDir.resolve("dist"));
            Files.createFile(tempDir.resolve("keep.txt"));

            Map<String, Object> result = tool.list(tempDir.toString());
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> files = (List<Map<String, Object>>) result.get("files");

            assertThat(files).extracting(f -> (String) f.get("name"))
                    .contains("keep.txt")
                    .doesNotContain("node_modules", ".git", "dist");
            assertThat((String) result.get("output")).contains("keep.txt");
            assertThat((String) result.get("output")).doesNotContain("node_modules/", ".git/", "dist/");
        }
    }

    @Nested
    class ErrorHandling {

        @Test
        void nonDirectoryPathReturnsError(@TempDir Path tempDir) throws IOException {
            Path file = tempDir.resolve("file.txt");
            Files.createFile(file);

            Map<String, Object> result = tool.list(file.toString());
            assertThat(result).containsKey("error");
            assertThat((String) result.get("error")).contains("Not a directory");
        }
    }

    @Nested
    class ToolDefinition {

        @Test
        void defineReturnsCorrectId() {
            com.winning.ihs.agentrt.tools.base.ToolInfo info = ListTool.define();
            assertThat(info.getId()).isEqualTo("list");
            assertThat(info.getDescription()).contains("List directory");
        }

        @Test
        void pathParameterExists() {
            com.winning.ihs.agentrt.tools.base.ToolInfo info = ListTool.define();
            assertThat(info.getParameters()).contains("path");
        }
    }
}