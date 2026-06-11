package com.winning.ihs.agentrt.core.agtjob;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.winning.ihs.agentrt.core.agtjob.JobRegistry;

/**
 * Mirrors TS test/job/registry.test.ts 1:1.
 *
 * Tests JobRegistry register, startAll, stopAll, getStatus.
 * Uses fake Job implementations (makeFakeJob) matching TS test helpers.
 *
 * NOTE: Nested class names intentionally differ from tested class names
 * to avoid Java inner class name collision.
 */
class JobRegistryTest {

    // ===== Helper: makeFakeJob — mirrors TS makeFakeJob =====

    /** Create a fake Job with optional isEnabled, startThrow, stopThrow overrides */
    static JobRegistry.Job makeFakeJob(
            String id, String name,
            boolean enabled,
            boolean startThrow,
            boolean stopThrow) {
        return new JobRegistry.Job() {
            @Override
            public String getId() { return id; }

            @Override
            public String getName() { return name; }

            @Override
            public boolean isEnabled(JobRegistry.JobConfig config) { return enabled; }

            @Override
            public void start() {
                if (startThrow) throw new RuntimeException("start failed");
            }

            @Override
            public void stop() {
                if (stopThrow) throw new RuntimeException("stop failed");
            }
        };
    }

    /** Create a fake Job with defaults: enabled=true, no throws */
    static JobRegistry.Job makeFakeJob(String id, String name) {
        return makeFakeJob(id, name, true, false, false);
    }

    // ===== Tests =====

    @Nested
    class RegistryTests {

        @Test
        void getStatusReturnsEmptyWhenNoJobsRegistered() {
            // TS: "getStatus returns empty when no jobs registered"
            JobRegistry registry = new JobRegistry();
            assertThat(registry.getStatus()).isEmpty();
        }

        @Test
        void registerAddsJobAndGetStatusListsItAsNotRunning() {
            // TS: "register adds job and getStatus lists it as not running"
            JobRegistry registry = new JobRegistry();
            JobRegistry.Job job = makeFakeJob("a", "Job A");
            registry.register(job);
            assertThat(registry.getStatus()).containsExactly(
                    new JobRegistry.JobStatus("a", "Job A", false)
            );
        }

        @Test
        void registerSameIdTwiceDoesNotDuplicate() {
            // TS: "register same id twice does not duplicate (warn logged)"
            JobRegistry registry = new JobRegistry();
            registry.register(makeFakeJob("x", "First"));
            registry.register(makeFakeJob("x", "Second"));
            assertThat(registry.getStatus()).hasSize(1);
            assertThat(registry.getStatus().get(0).getName()).isEqualTo("First");
        }

        @Test
        void startAllStartsOnlyEnabledJobsAndGetStatusShowsRunning() {
            // TS: "startAll starts only enabled jobs and getStatus shows running"
            JobRegistry registry = new JobRegistry();
            registry.register(makeFakeJob("on", "On", true, false, false));
            registry.register(makeFakeJob("off", "Off", false, false, false));
            registry.startAll(null); // config not used by our fake jobs

            List<JobRegistry.JobStatus> status = registry.getStatus();
            assertThat(status.stream().filter(s -> s.getId().equals("on")).map(JobRegistry.JobStatus::isRunning).findFirst().orElse(false))
                    .isTrue();
            assertThat(status.stream().filter(s -> s.getId().equals("off")).map(JobRegistry.JobStatus::isRunning).findFirst().orElse(false))
                    .isFalse();
        }

        @Test
        void stopAllStopsRunningJobsAndGetStatusShowsNotRunning() {
            // TS: "stopAll stops running jobs and getStatus shows not running"
            JobRegistry registry = new JobRegistry();
            registry.register(makeFakeJob("j", "J"));
            registry.startAll(null);
            assertThat(registry.getStatus().get(0).isRunning()).isTrue();
            registry.stopAll();
            assertThat(registry.getStatus().get(0).isRunning()).isFalse();
        }

        @Test
        void startAllCatchesJobStartErrorAndDoesNotMarkAsRunning() {
            // TS: "startAll catches job start error and does not mark as running"
            JobRegistry registry = new JobRegistry();
            registry.register(makeFakeJob("bad", "Bad", true, true, false));
            registry.startAll(null);
            List<JobRegistry.JobStatus> status = registry.getStatus();
            assertThat(status.stream().filter(s -> s.getId().equals("bad")).map(JobRegistry.JobStatus::isRunning).findFirst().orElse(false))
                    .isFalse();
        }

        @Test
        void stopAllCatchesJobStopErrorAndStillRemovesFromRunning() {
            // TS: "stopAll catches job stop error and still removes from running"
            JobRegistry registry = new JobRegistry();
            registry.register(makeFakeJob("bad", "Bad", true, false, true));
            registry.startAll(null);
            assertThat(registry.getStatus().get(0).isRunning()).isTrue();
            registry.stopAll();
            assertThat(registry.getStatus().get(0).isRunning()).isFalse();
        }
    }
}