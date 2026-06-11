package com.winning.ihs.agentrt.core.agtjob;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.winning.ihs.agentrt.core.agtjob.JobRegistry;
import com.winning.ihs.agentrt.core.agtjob.JobRunner;

/**
 * Mirrors TS test/job/index.test.ts 1:1.
 *
 * TS test uses Instance.provide and Config.get to set up runtime environment.
 * Java adaptation: uses JobRunner.startIfConfigured(ScheduleConfig) directly
 * without Spring Boot context dependency.
 *
 * The TS test verifies:
 * 1. startIfConfigured does nothing when no schedule enabled
 * 2. startIfConfigured registers and starts jobs when schedule enabled, stopAll stops them
 */
class JobIndexTest {

    @Nested
    class StartIfConfiguredStopAll {

        @Test
        void startIfConfiguredDoesNothingWhenNoScheduleEnabled() {
            // TS: "startIfConfigured does nothing when no schedule enabled"
            JobRegistry registry = new JobRegistry();
            JobRunner runner = new JobRunner(registry);

            JobRunner.ScheduleConfig config = new JobRunner.ScheduleConfig(
                    new JobRunner.ScheduleEntry(false, 60),
                    new JobRunner.ScheduleEntry(false, 1440)
            );

            runner.startIfConfigured(config);
            List<JobRegistry.JobStatus> status = registry.getStatus();
            assertThat(status.stream().allMatch(s -> !s.isRunning())).isTrue();
            assertThat(status).isEmpty();
        }

        @Test
        void startIfConfiguredRegistersAndStartsJobsWhenScheduleEnabled() {
            // TS: "startIfConfigured registers and starts jobs when schedule enabled, stopAll stops them"
            JobRegistry registry = new JobRegistry();
            JobRunner runner = new JobRunner(registry);

            JobRunner.ScheduleConfig config = new JobRunner.ScheduleConfig(
                    new JobRunner.ScheduleEntry(true, 60),
                    new JobRunner.ScheduleEntry(true, 1440)
            );

            runner.startIfConfigured(config);
            List<JobRegistry.JobStatus> statusAfterStart = registry.getStatus();
            assertThat(statusAfterStart).hasSize(2);
            assertThat(statusAfterStart.stream().map(JobRegistry.JobStatus::getId).sorted().toList())
                    .containsExactly("memory.daily", "memory.longTerm");
            assertThat(statusAfterStart.stream().allMatch(JobRegistry.JobStatus::isRunning)).isTrue();

            runner.stopAll();
            List<JobRegistry.JobStatus> statusAfterStop = registry.getStatus();
            assertThat(statusAfterStop).hasSize(2);
            assertThat(statusAfterStop.stream().allMatch(s -> !s.isRunning())).isTrue();
        }

        @Test
        void startIfConfiguredOnlyRegistersEnabledSchedule() {
            // Additional: only daily enabled
            JobRegistry registry = new JobRegistry();
            JobRunner runner = new JobRunner(registry);

            JobRunner.ScheduleConfig config = new JobRunner.ScheduleConfig(
                    new JobRunner.ScheduleEntry(true, 60),
                    new JobRunner.ScheduleEntry(false, 1440)
            );

            runner.startIfConfigured(config);
            List<JobRegistry.JobStatus> status = registry.getStatus();
            assertThat(status).hasSize(1);
            assertThat(status.get(0).getId()).isEqualTo("memory.daily");
            assertThat(status.get(0).isRunning()).isTrue();
        }

        @Test
        void startIfConfiguredDoesNothingWhenConfigIsNull() {
            // Additional: null config
            JobRegistry registry = new JobRegistry();
            JobRunner runner = new JobRunner(registry);

            runner.startIfConfigured(null);
            assertThat(registry.getStatus()).isEmpty();
        }

        @Test
        void startIfConfiguredDoesNothingWhenConfigHasNullEntries() {
            // Additional: config with null schedule entries
            JobRegistry registry = new JobRegistry();
            JobRunner runner = new JobRunner(registry);

            JobRunner.ScheduleConfig config = new JobRunner.ScheduleConfig();
            config.daily = null;
            config.longTerm = null;

            runner.startIfConfigured(config);
            assertThat(registry.getStatus()).isEmpty();
        }
    }
}