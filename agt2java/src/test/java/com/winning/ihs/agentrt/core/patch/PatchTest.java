package com.winning.ihs.agentrt.core.patch;

import com.winning.ihs.agentrt.core.patch.PatchHunks.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Mirrors TS test/patch/patch.test.ts 1:1.
 *
 * Tests PatchFacade parsePatch and applyPatch methods.
 * Uses @TempDir for filesystem tests.
 */
class PatchTest {

    @TempDir
    Path tempDir;

    @Nested
    class ParsePatch {

        @Test
        void shouldParseSimpleAddFilePatch() {
            String patchText = "*** Begin Patch\n*** Add File: test.txt\n+Hello World\n*** End Patch";

            ParseResult result = PatchFacade.parsePatch(patchText);
            assertThat(result.getHunks()).hasSize(1);
            AddHunk hunk = (AddHunk) result.getHunks().get(0);
            assertThat(hunk.getType()).isEqualTo("add");
            assertThat(hunk.getPath()).isEqualTo("test.txt");
            assertThat(hunk.getContents()).isEqualTo("Hello World");
        }

        @Test
        void shouldParseDeleteFilePatch() {
            String patchText = "*** Begin Patch\n*** Delete File: old.txt\n*** End Patch";

            ParseResult result = PatchFacade.parsePatch(patchText);
            assertThat(result.getHunks()).hasSize(1);
            DeleteHunk hunk = (DeleteHunk) result.getHunks().get(0);
            assertThat(hunk.getType()).isEqualTo("delete");
            assertThat(hunk.getPath()).isEqualTo("old.txt");
        }

        @Test
        void shouldParsePatchWithMultipleHunks() {
            String patchText = "*** Begin Patch\n*** Add File: new.txt\n+This is a new file\n*** Update File: existing.txt\n@@\n old line\n-new line\n+updated line\n*** End Patch";

            ParseResult result = PatchFacade.parsePatch(patchText);
            assertThat(result.getHunks()).hasSize(2);
            assertThat(result.getHunks().get(0).getType()).isEqualTo("add");
            assertThat(result.getHunks().get(1).getType()).isEqualTo("update");
        }

        @Test
        void shouldParseFileMoveOperation() {
            String patchText = "*** Begin Patch\n*** Update File: old-name.txt\n*** Move to: new-name.txt\n@@\n-Old content\n+New content\n*** End Patch";

            ParseResult result = PatchFacade.parsePatch(patchText);
            assertThat(result.getHunks()).hasSize(1);
            UpdateHunk hunk = (UpdateHunk) result.getHunks().get(0);
            assertThat(hunk.getType()).isEqualTo("update");
            assertThat(hunk.getPath()).isEqualTo("old-name.txt");
            assertThat(hunk.getMovePath()).isEqualTo("new-name.txt");
        }

        @Test
        void shouldThrowErrorForInvalidPatchFormat() {
            String invalidPatch = "This is not a valid patch";

            assertThatThrownBy(() -> PatchFacade.parsePatch(invalidPatch))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Invalid patch format");
        }
    }

    @Nested
    class ApplyPatch {

        @Test
        void shouldAddANewFile() throws IOException {
            String filePath = tempDir.resolve("new-file.txt").toString();
            String patchText = "*** Begin Patch\n*** Add File: " + filePath + "\n+Hello World\n+This is a new file\n*** End Patch";

            AffectedPaths result = PatchFacade.applyPatch(patchText);
            assertThat(result.getAdded()).hasSize(1);
            assertThat(result.getModified()).hasSize(0);
            assertThat(result.getDeleted()).hasSize(0);

            String content = Files.readString(Paths.get(result.getAdded().get(0)), StandardCharsets.UTF_8);
            assertThat(content).isEqualTo("Hello World\nThis is a new file");
        }

        @Test
        void shouldDeleteAnExistingFile() throws IOException {
            String filePath = tempDir.resolve("to-delete.txt").toString();
            Files.writeString(Paths.get(filePath), "This file will be deleted", StandardCharsets.UTF_8);

            String patchText = "*** Begin Patch\n*** Delete File: " + filePath + "\n*** End Patch";

            AffectedPaths result = PatchFacade.applyPatch(patchText);
            assertThat(result.getDeleted()).hasSize(1);
            assertThat(result.getDeleted().get(0)).isEqualTo(filePath);

            assertThat(Files.exists(Paths.get(filePath))).isFalse();
        }

        @Test
        void shouldUpdateAnExistingFile() throws IOException {
            String filePath = tempDir.resolve("to-update.txt").toString();
            Files.writeString(Paths.get(filePath), "line 1\nline 2\nline 3\n", StandardCharsets.UTF_8);

            String patchText = "*** Begin Patch\n*** Update File: " + filePath + "\n@@\n line 1\n-line 2\n+line 2 updated\n line 3\n*** End Patch";

            AffectedPaths result = PatchFacade.applyPatch(patchText);
            assertThat(result.getModified()).hasSize(1);
            assertThat(result.getModified().get(0)).isEqualTo(filePath);

            String content = Files.readString(Paths.get(filePath), StandardCharsets.UTF_8);
            assertThat(content).isEqualTo("line 1\nline 2 updated\nline 3\n");
        }

        @Test
        void shouldMoveAndUpdateAFile() throws IOException {
            String oldPath = tempDir.resolve("old-name.txt").toString();
            String newPath = tempDir.resolve("new-name.txt").toString();
            Files.writeString(Paths.get(oldPath), "old content\n", StandardCharsets.UTF_8);

            String patchText = "*** Begin Patch\n*** Update File: " + oldPath + "\n*** Move to: " + newPath + "\n@@\n-old content\n+new content\n*** End Patch";

            AffectedPaths result = PatchFacade.applyPatch(patchText);
            assertThat(result.getModified()).hasSize(1);
            assertThat(result.getModified().get(0)).isEqualTo(newPath);

            assertThat(Files.exists(Paths.get(oldPath))).isFalse();
            String newContent = Files.readString(Paths.get(newPath), StandardCharsets.UTF_8);
            assertThat(newContent).isEqualTo("new content\n");
        }

        @Test
        void shouldHandleMultipleOperationsInOnePatch() throws IOException {
            String file1 = tempDir.resolve("file1.txt").toString();
            String file2 = tempDir.resolve("file2.txt").toString();
            String file3 = tempDir.resolve("file3.txt").toString();

            Files.writeString(Paths.get(file1), "content 1", StandardCharsets.UTF_8);
            Files.writeString(Paths.get(file2), "content 2", StandardCharsets.UTF_8);

            String patchText = "*** Begin Patch\n*** Add File: " + file3 + "\n+new file content\n*** Update File: " + file1 + "\n@@\n-content 1\n+updated content 1\n*** Delete File: " + file2 + "\n*** End Patch";

            AffectedPaths result = PatchFacade.applyPatch(patchText);
            assertThat(result.getAdded()).hasSize(1);
            assertThat(result.getModified()).hasSize(1);
            assertThat(result.getDeleted()).hasSize(1);
        }

        @Test
        void shouldCreateParentDirectoriesWhenAddingFiles() throws IOException {
            String nestedPath = tempDir.resolve("deep").resolve("nested").resolve("file.txt").toString();

            String patchText = "*** Begin Patch\n*** Add File: " + nestedPath + "\n+Deep nested content\n*** End Patch";

            AffectedPaths result = PatchFacade.applyPatch(patchText);
            assertThat(result.getAdded()).hasSize(1);
            assertThat(result.getAdded().get(0)).isEqualTo(nestedPath);

            assertThat(Files.exists(Paths.get(nestedPath))).isTrue();
        }
    }

    @Nested
    class ErrorHandling {

        @Test
        void shouldThrowErrorWhenUpdatingNonExistentFile() {
            String nonExistent = tempDir.resolve("does-not-exist.txt").toString();

            String patchText = "*** Begin Patch\n*** Update File: " + nonExistent + "\n@@\n-old line\n+new line\n*** End Patch";

            assertThatThrownBy(() -> PatchFacade.applyPatch(patchText))
                    .isInstanceOf(IOException.class);
        }

        @Test
        void shouldThrowErrorWhenDeletingNonExistentFile() {
            String nonExistent = tempDir.resolve("does-not-exist.txt").toString();

            String patchText = "*** Begin Patch\n*** Delete File: " + nonExistent + "\n*** End Patch";

            assertThatThrownBy(() -> PatchFacade.applyPatch(patchText))
                    .isInstanceOf(IOException.class);
        }
    }

    @Nested
    class EdgeCases {

        @Test
        void shouldHandleEmptyFiles() throws IOException {
            String emptyFile = tempDir.resolve("empty.txt").toString();
            Files.writeString(Paths.get(emptyFile), "", StandardCharsets.UTF_8);

            String patchText = "*** Begin Patch\n*** Update File: " + emptyFile + "\n@@\n+First line\n*** End Patch";

            AffectedPaths result = PatchFacade.applyPatch(patchText);
            assertThat(result.getModified()).hasSize(1);

            String content = Files.readString(Paths.get(emptyFile), StandardCharsets.UTF_8);
            assertThat(content).isEqualTo("First line\n");
        }

        @Test
        void shouldHandleFilesWithNoTrailingNewline() throws IOException {
            String filePath = tempDir.resolve("no-newline.txt").toString();
            Files.writeString(Paths.get(filePath), "no newline", StandardCharsets.UTF_8);

            String patchText = "*** Begin Patch\n*** Update File: " + filePath + "\n@@\n-no newline\n+has newline now\n*** End Patch";

            AffectedPaths result = PatchFacade.applyPatch(patchText);
            assertThat(result.getModified()).hasSize(1);

            String content = Files.readString(Paths.get(filePath), StandardCharsets.UTF_8);
            assertThat(content).isEqualTo("has newline now\n");
        }

        @Test
        void shouldHandleMultipleUpdateChunksInSingleFile() throws IOException {
            String filePath = tempDir.resolve("multi-chunk.txt").toString();
            Files.writeString(Paths.get(filePath), "line 1\nline 2\nline 3\nline 4\n", StandardCharsets.UTF_8);

            String patchText = "*** Begin Patch\n*** Update File: " + filePath + "\n@@\n line 1\n-line 2\n+LINE 2\n@@\n line 3\n-line 4\n+LINE 4\n*** End Patch";

            AffectedPaths result = PatchFacade.applyPatch(patchText);
            assertThat(result.getModified()).hasSize(1);

            String content = Files.readString(Paths.get(filePath), StandardCharsets.UTF_8);
            assertThat(content).isEqualTo("line 1\nLINE 2\nline 3\nLINE 4\n");
        }
    }
}