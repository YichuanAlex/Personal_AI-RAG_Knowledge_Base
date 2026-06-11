package com.winning.ihs.agentrt.core.agtjob;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.winning.ihs.agentrt.core.agtjob.FileJobLogStore;
import com.winning.ihs.agentrt.core.agtjob.JobLogFactory;
import com.winning.ihs.agentrt.core.agtjob.JobLogStore;
import com.winning.ihs.agentrt.core.agtjob.NoOpJobLogStore;

/**
 * Mirrors TS test/job/log/factory.test.ts 1:1.
 *
 * TS test uses Instance.provide to set up runtime environment and then
 * calls JobLogFactory.get()/close(). Java adaptation uses
 * JobLogFactory.get(JobLogConfig)/close() directly without Spring Boot context.
 *
 * The TS test verifies:
 * 1. get() returns NoOpJobLogStore when standalone jobLog disabled
 * 2. get() returns FileJobLogStore when standalone jobLog enabled and config path set
 * 3. get() returns cached store, close() clears cache
 *
 * NOTE: We reset JobLogFactory._store before each test to avoid cross-test pollution.
 */
class JobLogFactoryTest {

    @TempDir
    Path tmpDir;

    /** Reset the static _store cache before each test */
    @AfterEach
    void resetFactory() {
        JobLogFactory.close();
    }

    @Nested
    class GetReturnsCorrectStore {

        @Test
        void getReturnsNoOpJobLogStoreWhenStandaloneJobLogDisabled() {
            // TS: "get() returns NoOpJobLogStore when standalone jobLog disabled"
            JobLogFactory.JobLogConfig config = new JobLogFactory.JobLogConfig(false, null, null);
            JobLogStore store = JobLogFactory.get(config);
            assertThat(store).isInstanceOf(NoOpJobLogStore.class);
            JobLogFactory.close();
        }

        @Test
        void getReturnsFileJobLogStoreWhenStandaloneJobLogEnabledAndConfigPathSet() throws IOException {
            // TS: "get() returns FileJobLogStore when standalone jobLog enabled and config path set"
            Path logDir = tmpDir.resolve(".run/log");
            Files.createDirectories(logDir);
            Path logPath = logDir.resolve("cronjob.log");

            JobLogFactory.JobLogConfig config = new JobLogFactory.JobLogConfig(
                    true,
                    logDir.toString(),
                    "cronjob.log"
            );

            JobLogStore store = JobLogFactory.get(config);
            assertThat(store).isInstanceOf(FileJobLogStore.class);

            // TS: store.append("INFO", "factory test message")
            store.append("INFO", "factory test message", null);

            String content = Files.readString(logPath, StandardCharsets.UTF_8);
            assertThat(content).contains("factory test message");
            JobLogFactory.close();
        }

        @Test
        void getReturnsCachedStoreCloseClearsCache() {
            // TS: "get() returns cached store, close() clears cache"
            JobLogFactory.JobLogConfig config = new JobLogFactory.JobLogConfig(false, null, null);

            JobLogStore a = JobLogFactory.get(config);
            JobLogStore b = JobLogFactory.get(config);
            assertThat(a).isSameAs(b); // cached store returned

            JobLogFactory.close();

            JobLogStore c = JobLogFactory.get(config);
            assertThat(c).isNotSameAs(a); // new store after close
            assertThat(c).isInstanceOf(NoOpJobLogStore.class);
            JobLogFactory.close();
        }

        @Test
        void getReturnsNoOpWhenConfigIsNull() {
            // Additional: null config defaults to NoOp
            JobLogStore store = JobLogFactory.get(null);
            assertThat(store).isInstanceOf(NoOpJobLogStore.class);
            JobLogFactory.close();
        }

        @Test
        void getReturnsNoOpWhenEnabledButNoPath() {
            // Additional: enabled=true but dir/filename not set
            JobLogFactory.JobLogConfig config = new JobLogFactory.JobLogConfig(true, null, null);
            JobLogStore store = JobLogFactory.get(config);
            assertThat(store).isInstanceOf(NoOpJobLogStore.class);
            JobLogFactory.close();
        }
    }
}