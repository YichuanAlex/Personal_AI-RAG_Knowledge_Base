package com.winning.ihs.agentic.modules.automation;

import com.winning.ihs.agentrt.base.model.JobDef;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ScheduleLabelFormatter {

    private static final Pattern FIXED_DELAY = Pattern.compile("^fixed_delay:(\\d+)([smh])?$", Pattern.CASE_INSENSITIVE);

    private ScheduleLabelFormatter() {}

    static String format(JobDef def) {
        if (def == null || def.getTriggerType() == null) {
            return "";
        }
        return switch (def.getTriggerType()) {
            case "cron" -> formatCron(def.getTriggerExpr());
            case "fixed_delay", "fixed_rate" -> formatInterval(def.getTriggerExpr());
            case "once" -> "单次";
            default -> def.getTriggerExpr() != null ? def.getTriggerExpr() : def.getTriggerType();
        };
    }

    private static String formatCron(String expr) {
        if (expr == null || expr.isBlank()) {
            return "";
        }
        String[] parts = expr.trim().split("\\s+");
        if (parts.length >= 6) {
            try {
                int minute = Integer.parseInt(parts[1]);
                int hour = Integer.parseInt(parts[2]);
                if ("*".equals(parts[3]) && "*".equals(parts[4])) {
                    return String.format("每天 %02d:%02d", hour, minute);
                }
            } catch (NumberFormatException ignored) {
                // fall through
            }
        }
        return expr.trim();
    }

    private static String formatInterval(String expr) {
        if (expr == null || expr.isBlank()) {
            return "按间隔";
        }
        Matcher m = FIXED_DELAY.matcher(expr.trim());
        if (m.matches()) {
            long n = Long.parseLong(m.group(1));
            String unit = m.group(2) != null ? m.group(2).toLowerCase() : "m";
            return switch (unit) {
                case "s" -> "每 " + n + " 秒";
                case "h" -> "每 " + n + " 小时";
                default -> "每 " + n + " 分钟";
            };
        }
        return expr.trim();
    }
}
