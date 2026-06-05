package com.winning.ihs.agentrt.core.job.schedule;

import com.winning.ihs.agentrt.base.model.JobDef;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class CronNextFireCalculatorTest {

    private final CronNextFireCalculator calculator = new CronNextFireCalculator();

    @Test
    void fixedDelayAddsInterval() {
        JobDef def = new JobDef();
        def.setTriggerType("fixed_delay");
        def.setTriggerExpr("fixed_delay:5m");
        long t0 = 1_700_000_000_000L;
        long next = calculator.nextFireAfter(def, t0);
        assertThat(next).isEqualTo(t0 + 5 * 60_000);
    }

    @Test
    void nextAfterSpringCron() {
        JobDef def = new JobDef();
        def.setTriggerType("cron");
        def.setTriggerExpr("0 0 8 * * ?");
        def.setTriggerTz("Asia/Shanghai");
        long t0 = 1_731_000_000_000L; // arbitrary
        long next = calculator.nextFireAfter(def, t0);
        assertThat(next).isGreaterThan(t0);
    }

    /** Spring 6 段：秒 分 时 …；0 5 18 * * ? = 每天 18:05:00（非 18:00:05）。 */
    @Test
    void cronSixFieldDailyAt1805() {
        JobDef def = new JobDef();
        def.setTriggerType("cron");
        def.setTriggerExpr("0 5 18 * * ?");
        def.setTriggerTz("Asia/Shanghai");
        long noon = ZonedDateTime.of(2026, 6, 4, 12, 0, 0, 0, ZoneId.of("Asia/Shanghai"))
                .toInstant().toEpochMilli();
        long next = calculator.nextFireAfter(def, noon);
        ZonedDateTime z = Instant.ofEpochMilli(next).atZone(ZoneId.of("Asia/Shanghai"));
        assertThat(z.getHour()).isEqualTo(18);
        assertThat(z.getMinute()).isEqualTo(5);
        assertThat(z.getSecond()).isEqualTo(0);
    }
}
