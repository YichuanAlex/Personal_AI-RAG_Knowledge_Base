package com.winning.ihs.agentrt.core.job.schedule;

import com.winning.ihs.agentrt.base.model.JobDef;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class JobNextFireSupportTest {

    @Test
    void initialNextFireCronIsAfterNowNotImmediate() {
        JobDef def = new JobDef();
        def.setTriggerType("cron");
        def.setTriggerExpr("0 55 18 * * ?");
        def.setTriggerTz("Asia/Shanghai");
        ZonedDateTime at = ZonedDateTime.of(2026, 6, 4, 18, 50, 0, 0, ZoneId.of("Asia/Shanghai"));
        long now = at.toInstant().toEpochMilli();
        long next = JobNextFireSupport.initialNextFire(def, now);
        ZonedDateTime z = Instant.ofEpochMilli(next).atZone(ZoneId.of("Asia/Shanghai"));
        assertThat(z.getHour()).isEqualTo(18);
        assertThat(z.getMinute()).isEqualTo(55);
        assertThat(next).isGreaterThan(now);
    }

    @Test
    void preserveNextFireWhenTriggerUnchanged() {
        JobDef existing = cronDef("0 55 18 * * ?");
        existing.setNextFireAt(System.currentTimeMillis() + 3_600_000);
        JobDef incoming = cronDef("0 55 18 * * ?");
        incoming.setTriggerExpr("0 55 18 * * ?");
        assertThat(JobNextFireSupport.shouldPreserveNextFire(existing, incoming, System.currentTimeMillis())).isTrue();
    }

    @Test
    void doNotPreserveWhenCronChanged() {
        JobDef existing = cronDef("0 55 18 * * ?");
        existing.setNextFireAt(System.currentTimeMillis() + 3_600_000);
        JobDef incoming = cronDef("0 0 8 * * ?");
        assertThat(JobNextFireSupport.shouldPreserveNextFire(existing, incoming, System.currentTimeMillis())).isFalse();
    }

    private static JobDef cronDef(String expr) {
        JobDef def = new JobDef();
        def.setTriggerType("cron");
        def.setTriggerExpr(expr);
        def.setTriggerTz("Asia/Shanghai");
        return def;
    }
}
