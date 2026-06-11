package com.winning.ihs.agentrt.core.agtjob;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.winning.ihs.agentrt.core.agtjob.FileJobLogStore;
import com.winning.ihs.agentrt.core.agtjob.JobLogStore;
import com.winning.ihs.agentrt.core.agtjob.NoOpJobLogStore;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/job/log/store.test.ts 1:1.
 *
 * Tests FileJobLogStore and NoOpJobLogStore.
 * Uses @TempDir for file-based tests.
 * Java API is synchronous (TS is async).
 *
 * NOTE: Nested class names intentionally differ from the tested class names
 * to avoid Java inner class name collision with imported classes in same package.
 */
class JobLogStoreTest {

    @TempDir
    Path tmpDir;

    @Nested
    class FileJobLogStoreTests {

        @Test
        void appendWritesLineToFileAndFormatIncludesServiceAndLevel() throws IOException {
            Path logPath = tmpDir.resolve("cronjob.log");
            Files.writeString(logPath, "", StandardCharsets.UTF_8);

            JobLogStore store = new FileJobLogStore(logPath.toString());
            store.append("INFO", "test message", Map.of("key", "value"));
            store.append("WARN", "second line", null);
            store.close();

            String content = Files.readString(logPath, StandardCharsets.UTF_8);
            assertThat(content).contains("service=memory.schedule");
            assertThat(content).contains("INFO");
            assertThat(content).contains("test message");
            assertThat(content).contains("key=value");
            assertThat(content).contains("WARN");
            assertThat(content).contains("second line");
        }

        @Test
        void appendWithNullExtraStillWorks() throws IOException {
            Path logPath = tmpDir.resolve("cronjob-null.log");
            Files.writeString(logPath, "", StandardCharsets.UTF_8);

            JobLogStore store = new FileJobLogStore(logPath.toString());
            store.append("INFO", "simple message", null);
            store.close();

            String content = Files.readString(logPath, StandardCharsets.UTF_8);
            assertThat(content).contains("INFO");
            assertThat(content).contains("simple message");
            assertThat(content).contains("service=memory.schedule");
        }

        @Test
        void closePreventsFurtherWrites() throws IOException {
            Path logPath = tmpDir.resolve("cronjob-closed.log");
            Files.writeString(logPath, "", StandardCharsets.UTF_8);

            JobLogStore store = new FileJobLogStore(logPath.toString());
            store.append("INFO", "before close", null);
            store.close();
            store.append("WARN", "after close", null); // should be ignored

            String content = Files.readString(logPath, StandardCharsets.UTF_8);
            assertThat(content).contains("before close");
            assertThat(content).doesNotContain("after close");
        }
    }

    @Nested
    class NoOpJobLogStoreTests {

        @Test
        void appendDoesNothing() {
            JobLogStore store = new NoOpJobLogStore();
            store.append("INFO", "ignored", Map.of("x", 1));
            // no exception, no side effects -- this is the test
        }

        @Test
        void closeDoesNothing() {
            JobLogStore store = new NoOpJobLogStore();
            store.close();
            // no exception -- this is the test
        }
    }
}