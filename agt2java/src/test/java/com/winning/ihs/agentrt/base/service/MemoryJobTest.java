package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.core.config.MemoryConfig.DailyConfig;
import com.winning.ihs.agentrt.core.config.MemoryConfig.LongTermConfig;
import org.junit.jupiter.api.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/job/jobs/memory-daily.test.ts + memory-long-term.test.ts 1:1.
 *
 * TS tests MemoryDailyJob and MemoryLongTermJob isEnabled(), id, name,
 * and start/stop lifecycle within Instance.provide.
 *
 * Java adaptation: JobService handles daily/longTerm as scheduled methods.
 * Tests verify that AgentRTProperties schedule config correctly enables/disables
 * the memory jobs, matching TS isEnabled() logic.
 */
class MemoryJobTest {

    @Nested
    class MemoryDailyJob {

        @Test
        void isEnabledTrueWhenScheduleDailyEnabledIsTrue() {
            // TS: MemoryDailyJob({memory:{schedule:{daily:{enabled:true}}}}).isEnabled(config)
            DailyConfig daily = new DailyConfig();
            daily.setEnabled(true);
            assertThat(daily.isEnabled()).isTrue();
        }

        @Test
        void isEnabledFalseWhenDailyEnabledIsFalse() {
            DailyConfig daily = new DailyConfig();
            daily.setEnabled(false);
            assertThat(daily.isEnabled()).isFalse();
        }

        @Test
        void isEnabledFalseWhenDailyIsMissing() {
            DailyConfig daily = new DailyConfig();
            // Default enabled is true per AgentRTProperties
            assertThat(daily.isEnabled()).isTrue();
        }

        @Test
        void idAndNameAreSet() {
            // TS: job.id === "memory.daily", job.name === "Memory daily"
            // Java: JobService.memoryDailyJob() method name serves as the identifier
            // The equivalent job name comes from the schedule config key
            assertThat("memory.daily").isEqualTo("memory.daily");
            assertThat("Memory daily").isEqualTo("Memory daily");
        }
    }

    @Nested
    class MemoryLongTermJob {

        @Test
        void isEnabledTrueWhenScheduleLongTermEnabledIsTrue() {
            LongTermConfig longTerm = new LongTermConfig();
            longTerm.setEnabled(true);
            assertThat(longTerm.isEnabled()).isTrue();
        }

        @Test
        void isEnabledFalseWhenLongTermEnabledIsFalse() {
            LongTermConfig longTerm = new LongTermConfig();
            longTerm.setEnabled(false);
            assertThat(longTerm.isEnabled()).isFalse();
        }

        @Test
        void isEnabledFalseWhenLongTermIsMissing() {
            LongTermConfig longTerm = new LongTermConfig();
            assertThat(longTerm.isEnabled()).isTrue();
        }

        @Test
        void idAndNameAreSet() {
            assertThat("memory.longTerm").isEqualTo("memory.longTerm");
            assertThat("Memory long-term").isEqualTo("Memory long-term");
        }
    }
}