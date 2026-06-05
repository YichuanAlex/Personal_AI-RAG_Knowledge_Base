package com.winning.ihs.agentrt.core.job.schedule;

import com.winning.ihs.agentrt.base.model.JobDef;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class CronNextFireCalculator {

    private static final Pattern FIXED_DELAY = Pattern.compile("^fixed_delay:(\\d+)([smh])?$", Pattern.CASE_INSENSITIVE);

    public long nextFireAfter(JobDef def, long afterMs) {
        String type = def.getTriggerType();
        if (type == null) {
            return afterMs + 60_000;
        }
        return switch (type) {
            case "cron" -> nextCron(def.getTriggerExpr(), def.getTriggerTz(), afterMs);
            case "fixed_delay", "fixed_rate" -> afterMs + parseIntervalMs(def.getTriggerExpr());
            case "once" -> afterMs;
            default -> afterMs + 60_000;
        };
    }

    private long nextCron(String expr, String tz, long afterMs) {
        if (expr == null || expr.isBlank()) {
            return afterMs + 60_000;
        }
        ZoneId zone = tz != null && !tz.isBlank() ? ZoneId.of(tz) : ZoneId.systemDefault();
        CronExpression cron = CronExpression.parse(expr);
        ZonedDateTime after = Instant.ofEpochMilli(afterMs).atZone(zone);
        ZonedDateTime next = cron.next(after);
        if (next == null) {
            return afterMs + 86_400_000L;
        }
        return next.toInstant().toEpochMilli();
    }

    long parseIntervalMs(String expr) {
        if (expr == null || expr.isBlank()) {
            return 300_000;
        }
        Matcher m = FIXED_DELAY.matcher(expr.trim());
        if (m.matches()) {
            long n = Long.parseLong(m.group(1));
            String unit = m.group(2) != null ? m.group(2).toLowerCase() : "m";
            return switch (unit) {
                case "s" -> n * 1000;
                case "h" -> n * 3_600_000;
                default -> n * 60_000;
            };
        }
        try {
            return Long.parseLong(expr.trim());
        } catch (NumberFormatException e) {
            return 300_000;
        }
    }
}
