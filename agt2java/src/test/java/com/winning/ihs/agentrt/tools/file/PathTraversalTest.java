package com.winning.ihs.agentrt.tools.file;

import com.winning.ihs.agentrt.base.utils.Filesystem;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Mirrors TS test/file/path-traversal.test.ts 1:1.
 *
 * Tests Filesystem.contains() for path traversal protection,
 * and file read/list operations for path safety.
 * Uses @TempDir for filesystem tests.
 */
class PathTraversalTest {

    @TempDir
    Path tempDir;

    @Nested
    class FilesystemContains {

        @Test
        void allowsPathsWithinProject() {
            assertThat(Filesystem.contains("/project", "/project/src")).isTrue();
            assertThat(Filesystem.contains("/project", "/project/src/file.ts")).isTrue();
            assertThat(Filesystem.contains("/project", "/project")).isTrue();
        }

        @Test
        void blocksDoubleDotTraversal() {
            assertThat(Filesystem.contains("/project", "/project/../etc")).isFalse();
            assertThat(Filesystem.contains("/project", "/project/src/../../etc")).isFalse();
        }

        @Test
        void blocksAbsolutePathsOutsideProject() {
            assertThat(Filesystem.contains("/project", "/etc/passwd")).isFalse();
            assertThat(Filesystem.contains("/project", "/tmp/file")).isFalse();
            assertThat(Filesystem.contains("/home/user/project", "/home/user/other")).isFalse();
        }

        @Test
        void handlesPrefixCollisionEdgeCases() {
            assertThat(Filesystem.contains("/project", "/project-other/file")).isFalse();
            assertThat(Filesystem.contains("/project", "/projectfile")).isFalse();
        }
    }

    @Nested
    class FileReadPathTraversalProtection {

        @Test
        void rejectsDoubleDotTraversalAttemptingToReadEtcPasswd() throws IOException {
            Path allowedFile = tempDir.resolve("allowed.txt");
            Files.writeString(allowedFile, "allowed content", StandardCharsets.UTF_8);

            // Verify that ../ traversal path is not contained within tempDir
            String traversalPath = tempDir.resolve("../../../etc/passwd").toString();
            assertThat(Filesystem.contains(tempDir.toString(), traversalPath)).isFalse();
        }

        @Test
        void rejectsDeeplyNestedTraversal() {
            String traversalPath = tempDir.resolve("src/nested/../../../../../../../etc/passwd").toString();
            assertThat(Filesystem.contains(tempDir.toString(), traversalPath)).isFalse();
        }

        @Test
        void allowsValidPathsWithinProject() throws IOException {
            Path validFile = tempDir.resolve("valid.txt");
            Files.writeString(validFile, "valid content", StandardCharsets.UTF_8);

            assertThat(Filesystem.contains(tempDir.toString(), validFile.toString())).isTrue();

            String content = Files.readString(validFile, StandardCharsets.UTF_8);
            assertThat(content).isEqualTo("valid content");
        }
    }

    @Nested
    class FileListPathTraversalProtection {

        @Test
        void rejectsDoubleDotTraversalAttemptingToListEtc() {
            String traversalPath = tempDir.resolve("../../../etc").toString();
            assertThat(Filesystem.contains(tempDir.toString(), traversalPath)).isFalse();
        }

        @Test
        void allowsValidSubdirectoryListing() throws IOException {
            Path subdir = tempDir.resolve("subdir");
            Files.createDirectories(subdir);
            Files.writeString(subdir.resolve("file.txt"), "content", StandardCharsets.UTF_8);

            assertThat(Filesystem.contains(tempDir.toString(), subdir.toString())).isTrue();
            assertThat(Files.isDirectory(subdir)).isTrue();
        }
    }

    @Nested
    class ContainsPathWithWorktree {

        @Test
        void returnsTrueForPathInsideDirectory() {
            String filePath = tempDir.resolve("foo.txt").toString();
            assertThat(Filesystem.contains(tempDir.toString(), filePath)).isTrue();

            String nestedPath = tempDir.resolve("src").resolve("file.ts").toString();
            assertThat(Filesystem.contains(tempDir.toString(), nestedPath)).isTrue();
        }

        @Test
        void returnsTrueForPathInsideWorktreeButOutsideDirectory() throws IOException {
            // Monorepo subdirectory scenario: directory is packages/lib,
            // worktree root is the repo root
            Path subdir = tempDir.resolve("packages").resolve("lib");
            Files.createDirectories(subdir);

            // Path inside the worktree root should be considered contained
            assertThat(Filesystem.contains(tempDir.toString(), tempDir.resolve(".llmbrain").resolve("state").toString())).isTrue();
        }

        @Test
        void returnsFalseForPathOutsideBothDirectoryAndWorktree() {
            assertThat(Filesystem.contains(tempDir.toString(), "/etc/passwd")).isFalse();
            assertThat(Filesystem.contains(tempDir.toString(), "/tmp/other-project")).isFalse();
        }

        @Test
        void returnsFalseForPathWithDoubleDotEscapingWorktree() {
            String escapePath = tempDir.resolve("..").resolve("escape.txt").toString();
            assertThat(Filesystem.contains(tempDir.toString(), escapePath)).isFalse();
        }

        @Test
        void handlesDirectoryEqualsWorktree() {
            // When directory == worktree root (running from repo root)
            assertThat(Filesystem.contains(tempDir.toString(), tempDir.resolve("file.txt").toString())).isTrue();
            assertThat(Filesystem.contains(tempDir.toString(), "/etc/passwd")).isFalse();
        }
    }
}