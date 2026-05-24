package com.winning.ihs.agentrt.base.utils;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/util/filesystem.test.ts 1:1.
 *
 * Tests Filesystem.exists() and isDir() static methods.
 * Uses @TempDir for filesystem tests.
 */
class FilesystemTest {

    @TempDir
    Path tmpDir;

    @Nested
    class Exists {

        @Test
        void existsIsTrueForFilesAndDirectories() throws Exception {
            Path dir = tmpDir.resolve("dir");
            Path file = tmpDir.resolve("file.txt");
            Path missing = tmpDir.resolve("missing");

            Files.createDirectories(dir);
            Files.writeString(file, "hello");

            assertThat(Filesystem.exists(dir.toString())).isTrue();
            assertThat(Filesystem.exists(file.toString())).isTrue();
            assertThat(Filesystem.exists(missing.toString())).isFalse();
        }
    }

    @Nested
    class IsDir {

        @Test
        void isDirIsTrueOnlyForDirectories() throws Exception {
            Path dir = tmpDir.resolve("dir");
            Path file = tmpDir.resolve("file.txt");
            Path missing = tmpDir.resolve("missing");

            Files.createDirectories(dir);
            Files.writeString(file, "hello");

            assertThat(Filesystem.isDir(dir.toString())).isTrue();
            assertThat(Filesystem.isDir(file.toString())).isFalse();
            assertThat(Filesystem.isDir(missing.toString())).isFalse();
        }
    }

    @Nested
    class NormalizePath {

        @Test
        void normalizePathReturnsOriginalOnNonWindows() {
            // On macOS/Linux, normalizePath just returns the input
            String original = "/some/path/to/file";
            assertThat(Filesystem.normalizePath(original)).isEqualTo(original);
        }
    }

    @Nested
    class Overlaps {

        @Test
        void overlappingPathsReturnsTrue() {
            assertThat(Filesystem.overlaps("/a/b", "/a/b/c")).isTrue();
            assertThat(Filesystem.overlaps("/a/b/c", "/a/b")).isTrue();
            assertThat(Filesystem.overlaps("/a/b", "/a/b")).isTrue();
        }

        @Test
        void nonOverlappingPathsReturnsFalse() {
            assertThat(Filesystem.overlaps("/a/b", "/c/d")).isFalse();
        }
    }

    @Nested
    class Contains {

        @Test
        void containsReturnsTrueForChildPath() {
            assertThat(Filesystem.contains("/a/b", "/a/b/c")).isTrue();
            assertThat(Filesystem.contains("/a/b", "/a/b")).isTrue();
        }

        @Test
        void containsReturnsFalseForNonChildPath() {
            assertThat(Filesystem.contains("/a/b", "/c/d")).isFalse();
            assertThat(Filesystem.contains("/a/b", "/a")).isFalse();
        }
    }

    @Nested
    class FindUp {

        @Test
        void findUpReturnsMatchingFiles() throws Exception {
            Path targetFile = tmpDir.resolve("agentrt.json");
            Files.writeString(targetFile, "{}");

            assertThat(Filesystem.findUp("agentrt.json", tmpDir.toString()))
                    .contains(targetFile.toString());
        }

        @Test
        void findUpReturnsEmptyWhenNoMatch() {
            assertThat(Filesystem.findUp("nonexistent.txt", tmpDir.toString())).isEmpty();
        }
    }
}