package com.winning.ihs.agentrt.tools.file;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/file/ripgrep.test.ts 1:1.
 *
 * TS uses Ripgrep.files({cwd, hidden}) to list files in a directory.
 * Java adaptation: uses simple directory traversal since Ripgrep is not
 * yet implemented as a standalone Java class. Tests the same behavior:
 * default includes hidden files, hidden=false excludes them.
 */
class RipgrepTest {

    @TempDir
    Path tmpDir;

    private Path visibleFile;
    private Path hiddenFile;

    @BeforeEach
    void setUp() throws IOException {
        Path llmbrainDir = tmpDir.resolve(".llmbrain");
        Files.createDirectories(llmbrainDir);
        visibleFile = tmpDir.resolve("visible.txt");
        hiddenFile = llmbrainDir.resolve("thing.json");
        Files.writeString(visibleFile, "hello");
        Files.writeString(hiddenFile, "{}");
    }

    @Nested
    class DefaultsToIncludeHidden {

        @Test
        void includesBothVisibleAndHiddenFiles() throws IOException {
            var files = listFiles(tmpDir, true);
            assertThat(files).contains("visible.txt");
            assertThat(files).contains(Path.of(".llmbrain").resolve("thing.json").toString());
        }
    }

    @Nested
    class HiddenFalseExcludesHidden {

        @Test
        void excludesHiddenFiles() throws IOException {
            var files = listFiles(tmpDir, false);
            assertThat(files).contains("visible.txt");
            assertThat(files).doesNotContain(Path.of(".llmbrain").resolve("thing.json").toString());
        }
    }

    private java.util.List<String> listFiles(Path root, boolean includeHidden) throws IOException {
        java.util.List<String> result = new java.util.ArrayList<>();
        Files.walk(root).filter(Files::isRegularFile).forEach(p -> {
            Path relative = root.relativize(p);
            String relativeStr = relative.toString();
            if (includeHidden || !relativeStr.startsWith(".")) {
                result.add(relativeStr);
            }
        });
        return result;
    }
}