package com.winning.ihs.agentrt.base.utils;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Nested;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mirrors TS test/util/format.test.ts 1:1.
 * Tests Format.formatDuration() static method.
 */
class FormatTest {

    @Nested
    class FormatDuration {

        @Test
        void returnsEmptyStringForZeroOrNegativeValues() {
            assertThat(Format.formatDuration(0)).isEmpty();
            assertThat(Format.formatDuration(-1)).isEmpty();
            assertThat(Format.formatDuration(-100)).isEmpty();
        }

        @Test
        void formatsSecondsUnderAMinute() {
            assertThat(Format.formatDuration(1)).isEqualTo("1s");
            assertThat(Format.formatDuration(30)).isEqualTo("30s");
            assertThat(Format.formatDuration(59)).isEqualTo("59s");
        }

        @Test
        void formatsMinutesUnderAnHour() {
            assertThat(Format.formatDuration(60)).isEqualTo("1m");
            assertThat(Format.formatDuration(61)).isEqualTo("1m 1s");
            assertThat(Format.formatDuration(90)).isEqualTo("1m 30s");
            assertThat(Format.formatDuration(120)).isEqualTo("2m");
            assertThat(Format.formatDuration(330)).isEqualTo("5m 30s");
            assertThat(Format.formatDuration(3599)).isEqualTo("59m 59s");
        }

        @Test
        void formatsHoursUnderADay() {
            assertThat(Format.formatDuration(3600)).isEqualTo("1h");
            assertThat(Format.formatDuration(3660)).isEqualTo("1h 1m");
            assertThat(Format.formatDuration(7200)).isEqualTo("2h");
            assertThat(Format.formatDuration(8100)).isEqualTo("2h 15m");
            assertThat(Format.formatDuration(86399)).isEqualTo("23h 59m");
        }

        @Test
        void formatsDaysUnderAWeek() {
            assertThat(Format.formatDuration(86400)).isEqualTo("~1 day");
            assertThat(Format.formatDuration(172800)).isEqualTo("~2 days");
            assertThat(Format.formatDuration(259200)).isEqualTo("~3 days");
            assertThat(Format.formatDuration(604799)).isEqualTo("~6 days");
        }

        @Test
        void formatsWeeks() {
            assertThat(Format.formatDuration(604800)).isEqualTo("~1 week");
            assertThat(Format.formatDuration(1209600)).isEqualTo("~2 weeks");
            assertThat(Format.formatDuration(1609200)).isEqualTo("~2 weeks");
        }

        @Test
        void handlesBoundaryValuesCorrectly() {
            assertThat(Format.formatDuration(59)).isEqualTo("59s");
            assertThat(Format.formatDuration(60)).isEqualTo("1m");
            assertThat(Format.formatDuration(3599)).isEqualTo("59m 59s");
            assertThat(Format.formatDuration(3600)).isEqualTo("1h");
            assertThat(Format.formatDuration(86399)).isEqualTo("23h 59m");
            assertThat(Format.formatDuration(86400)).isEqualTo("~1 day");
            assertThat(Format.formatDuration(604799)).isEqualTo("~6 days");
            assertThat(Format.formatDuration(604800)).isEqualTo("~1 week");
        }
    }
}