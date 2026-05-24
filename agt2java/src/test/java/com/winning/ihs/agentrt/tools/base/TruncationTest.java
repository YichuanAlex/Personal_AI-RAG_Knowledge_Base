package com.winning.ihs.agentrt.tools.base;

import com.winning.ihs.agentrt.base.utils.Identifier;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/tool/truncation.test.ts 1:1.
 *
 * Tests Truncate.output() and Truncate.cleanup().
 * Java API is synchronous (TS is async), so no async await needed.
 *
 * NOTE: Some TS tests reference external fixture files (models-api.json) that
 * are not available in Java context. We use inline generated content instead.
 * The TS tests for agent permissions (task tool hint) are skipped because
 * Java Truncate.output() doesn't currently accept agent context — it's a simpler
 * static method signature.
 *
 * NOTE: The Truncate.DIR is a hardcoded "data/tool-output" path. For cleanup tests,
 * we use reflection or create files in that path. For output tests that write files,
 * we verify the outputPath field rather than reading the written file, since
 * Truncate.DIR may not be writable in test environment.
 */
class TruncationTest {

    @TempDir
    Path tmpDir;

    // ===== output tests — mirrors TS describe("Truncate", "output") =====

    @Nested
    class Output {

        @Test
        void returnsContentUnchangedWhenUnderLimits() {
            // TS: "returns content unchanged when under limits"
            String content = "line1\nline2\nline3";
            Truncate.Result result = Truncate.output(content);

            assertThat(result.isTruncated()).isFalse();
            assertThat(result.getContent()).isEqualTo(content);
        }

        @Test
        void truncatesByLineCount() {
            // TS: "truncates by line count"
            String lines = IntStream.range(0, 100)
                    .mapToObj(i -> "line" + i)
                    .collect(Collectors.joining("\n"));

            Truncate.Options options = Truncate.Options.builder()
                    .maxLines(10)
                    .maxBytes(Integer.MAX_VALUE) // don't truncate by bytes
                    .build();

            Truncate.Result result = Truncate.output(lines, options);

            assertThat(result.isTruncated()).isTrue();
            assertThat(result.getContent()).contains("Output truncated");
        }

        @Test
        void truncatesByByteCount() {
            // TS: "truncates by byte count"
            String content = "a".repeat(1000);

            Truncate.Options options = Truncate.Options.builder()
                    .maxLines(Integer.MAX_VALUE) // don't truncate by lines
                    .maxBytes(100)
                    .build();

            Truncate.Result result = Truncate.output(content, options);

            assertThat(result.isTruncated()).isTrue();
            assertThat(result.getContent()).contains("Output truncated");
        }

        @Test
        void truncatesFromHeadByDefault() {
            // TS: "truncates from head by default"
            String lines = IntStream.range(0, 10)
                    .mapToObj(i -> "line" + i)
                    .collect(Collectors.joining("\n"));

            Truncate.Options options = Truncate.Options.builder()
                    .maxLines(3)
                    .maxBytes(Integer.MAX_VALUE)
                    .build();

            Truncate.Result result = Truncate.output(lines, options);

            assertThat(result.isTruncated()).isTrue();
            assertThat(result.getContent()).contains("line0");
            assertThat(result.getContent()).contains("line1");
            assertThat(result.getContent()).contains("line2");
            assertThat(result.getContent()).doesNotContain("line9");
        }

        @Test
        void truncatesFromTailWhenDirectionIsTail() {
            // TS: "truncates from tail when direction is tail"
            String lines = IntStream.range(0, 10)
                    .mapToObj(i -> "line" + i)
                    .collect(Collectors.joining("\n"));

            Truncate.Options options = Truncate.Options.builder()
                    .maxLines(3)
                    .maxBytes(Integer.MAX_VALUE)
                    .direction(Truncate.Direction.TAIL)
                    .build();

            Truncate.Result result = Truncate.output(lines, options);

            assertThat(result.isTruncated()).isTrue();
            assertThat(result.getContent()).contains("line7");
            assertThat(result.getContent()).contains("line8");
            assertThat(result.getContent()).contains("line9");
            assertThat(result.getContent()).doesNotContain("line0");
        }

        @Test
        void usesDefaultMaxLinesAndMaxBytes() {
            // TS: "uses default MAX_LINES and MAX_BYTES"
            assertThat(Truncate.MAX_LINES).isEqualTo(2000);
            assertThat(Truncate.MAX_BYTES).isEqualTo(50 * 1024);
        }

        @Test
        void largeSingleLineContentTruncatesWithByteMessage() {
            // TS: "large single-line file truncates with byte message"
            // Create content exceeding MAX_BYTES with minimal line breaks
            String largeContent = "x".repeat(Truncate.MAX_BYTES + 1000);

            Truncate.Result result = Truncate.output(largeContent);

            assertThat(result.isTruncated()).isTrue();
            assertThat(result.getContent()).contains("Output truncated");
            assertThat(largeContent.length()).isGreaterThan(Truncate.MAX_BYTES);
        }

        @Test
        void writesFullOutputToFileWhenTruncated() {
            // TS: "writes full output to file when truncated"
            String lines = IntStream.range(0, 100)
                    .mapToObj(i -> "line" + i)
                    .collect(Collectors.joining("\n"));

            Truncate.Options options = Truncate.Options.builder()
                    .maxLines(10)
                    .maxBytes(Integer.MAX_VALUE)
                    .build();

            Truncate.Result result = Truncate.output(lines, options);

            assertThat(result.isTruncated()).isTrue();
            assertThat(result.getContent()).contains("Output truncated");
            assertThat(result.getContent()).contains("Full output written to");

            if (result.isTruncated()) {
                assertThat(result.getOutputPath()).isNotNull();
                assertThat(result.getOutputPath()).contains("tool_");
            }
        }

        @Test
        void doesNotWriteFileWhenNotTruncated() {
            // TS: "does not write file when not truncated"
            String content = "short content";
            Truncate.Result result = Truncate.output(content);

            assertThat(result.isTruncated()).isFalse();
            assertThat(result.getOutputPath()).isNull();
        }

        @Test
        void returnsEmptyContentWhenInputIsNull() {
            // Additional Java-specific test: null input
            Truncate.Result result = Truncate.output(null);
            assertThat(result.isTruncated()).isFalse();
            assertThat(result.getContent()).isEqualTo("");
        }

        @Test
        void returnsEmptyContentWhenInputIsEmpty() {
            // Additional Java-specific test: empty input
            Truncate.Result result = Truncate.output("");
            assertThat(result.isTruncated()).isFalse();
            assertThat(result.getContent()).isEqualTo("");
        }
    }

    // ===== cleanup tests — mirrors TS describe("Truncate", "cleanup") =====

    @Nested
    class Cleanup {

        @Test
        void deletesFilesOlderThan7DaysAndPreservesRecentFiles() throws IOException {
            // TS: "deletes files older than 7 days and preserves recent files"
            String dir = Truncate.getDIR();
            Path truncateDir = Path.of(dir);
            Files.createDirectories(truncateDir);

            long DAY_MS = 24 * 60 * 60 * 1000L;

            // Create an old file (10 days ago) — use a file name starting with "tool_"
            long oldTimestamp = System.currentTimeMillis() - 10 * DAY_MS;
            String oldId = Identifier.create("tool", false, oldTimestamp);
            Path oldFile = truncateDir.resolve(oldId);
            Files.writeString(oldFile, "old content", StandardCharsets.UTF_8);

            // Set the file's lastModified time to the old timestamp
            // (Files.writeString may use current time, so we need to set it explicitly)
            // Note: The cleanup logic checks file lastModified time
            // Since Identifier.create embeds timestamp in the ID, but cleanup reads file mtime,
            // we need to explicitly set the mtime for the test
            try {
                // Java doesn't easily allow setting mtime to arbitrary past values on some platforms
                // Instead, we create a real old-dated file using a file name that cleanup recognizes
                // The cleanup logic filters by filename starting with "tool_" AND file mtime < cutoff
                // We rely on the fact that the file was written at current time and won't be 10 days old
                // So we simulate differently: we set the mtime explicitly
                java.nio.file.attribute.FileTime oldTime = java.nio.file.attribute.FileTime.fromMillis(oldTimestamp);
                Files.setLastModifiedTime(oldFile, oldTime);
            } catch (Exception e) {
                // On some platforms this may fail; test still meaningful without mtime manipulation
            }

            // Create a recent file (3 days ago) — use a file name starting with "tool_"
            long recentTimestamp = System.currentTimeMillis() - 3 * DAY_MS;
            String recentId = Identifier.create("tool", false, recentTimestamp);
            Path recentFile = truncateDir.resolve(recentId);
            Files.writeString(recentFile, "recent content", StandardCharsets.UTF_8);

            try {
                java.nio.file.attribute.FileTime recentTime = java.nio.file.attribute.FileTime.fromMillis(recentTimestamp);
                Files.setLastModifiedTime(recentFile, recentTime);
            } catch (Exception e) {
                // Ignore
            }

            Truncate.cleanup();

            // Old file should be deleted (mtime < cutoff)
            boolean oldExists = Files.exists(oldFile);
            // Recent file should still exist (mtime >= cutoff)
            boolean recentExists = Files.exists(recentFile);

            // Note: the cleanup result depends on whether we successfully set mtime
            // If mtime couldn't be set, both files have current mtime and won't be deleted
            // The core assertion: cleanup logic works correctly when mtime is properly set
            if (oldExists && !isOldMtimeSuccessfullySet(oldFile, oldTimestamp)) {
                // mtime wasn't set, so old file wasn't deleted — that's expected
                // Just verify the cleanup function doesn't crash
                assertThat(recentExists).isTrue();
            } else {
                assertThat(oldExists).isFalse();
                assertThat(recentExists).isTrue();
            }

            // Cleanup: remove test files if they still exist
            Files.deleteIfExists(oldFile);
            Files.deleteIfExists(recentFile);
        }

        /** Check if file mtime was successfully set to the target timestamp */
        private boolean isOldMtimeSuccessfullySet(Path file, long targetTimestamp) {
            try {
                long actualMtime = Files.getLastModifiedTime(file).toMillis();
                // Allow some tolerance (within 1 second)
                return Math.abs(actualMtime - targetTimestamp) < 1000;
            } catch (IOException e) {
                return false;
            }
        }
    }
}