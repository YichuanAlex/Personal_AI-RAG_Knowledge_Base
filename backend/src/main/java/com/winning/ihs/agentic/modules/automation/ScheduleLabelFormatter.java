package com.winning.ihs.agentic.modules.automation;

import com.winning.ihs.agentrt.base.model.JobDef;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ScheduleLabelFormatter {

    private static final Pattern FIXED_DELAY = Pattern.compile("^fixed_delay:(\\d+)([smh])?$", Pattern.CASE_INSENSITIVE);
    private static final DateTimeFormatter ONCE_FMT = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm");
    private static final ZoneId TZ = ZoneId.of("Asia/Shanghai");

    private static final String[] WEEKDAY_LABELS = {"周日", "周一", "周二", "周三", "周四", "周五", "周六"};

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

    static String formatFromUi(Map<String, Object> ui, Long onceAtMs) {
        if (ui == null || ui.isEmpty()) {
            return "";
        }
        String mode = stringValue(ui.get("mode"));
        if ("once".equals(mode)) {
            return formatOnceLabel(ui, onceAtMs);
        }
        if ("interval".equals(mode)) {
            return formatIntervalUi(ui);
        }
        return formatCycleUi(ui);
    }

    private static String formatCycleUi(Map<String, Object> ui) {
        int hour = intValue(ui.get("hour"), 9);
        int minute = intValue(ui.get("minute"), 0);
        String time = String.format("%02d:%02d", hour, minute);
        String kind = stringValue(ui.get("cycleKind"));
        if (kind == null || kind.isBlank()) {
            kind = "daily";
        }
        return switch (kind) {
            case "weekly" -> "每周 " + time;
            case "biweekly" -> "双周 " + time;
            case "monthly" -> "每月 " + time;
            case "yearly" -> "每年 " + time;
            default -> "每天 " + time;
        };
    }

    private static String formatIntervalUi(Map<String, Object> ui) {
        int hours = intValue(ui.get("intervalHours"), 1);
        List<Integer> weekdays = weekdayList(ui.get("weekdays"));
        if (weekdays.isEmpty()) {
            return "每 " + hours + " 小时";
        }
        StringBuilder sb = new StringBuilder("每 ").append(hours).append(" 小时（");
        for (int i = 0; i < weekdays.size(); i++) {
            if (i > 0) sb.append('、');
            sb.append(weekdayLabel(weekdays.get(i)));
        }
        sb.append('）');
        return sb.toString();
    }

    private static String formatOnceLabel(Map<String, Object> ui, Long onceAtMs) {
        String date = stringValue(ui.get("onceDate"));
        String time = stringValue(ui.get("onceTime"));
        if (date != null && time != null && !date.isBlank() && !time.isBlank()) {
            return "单次 " + date.replace('-', '/') + " " + time;
        }
        if (onceAtMs != null && onceAtMs > 0) {
            return "单次 " + ONCE_FMT.format(Instant.ofEpochMilli(onceAtMs).atZone(TZ));
        }
        return "单次";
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
                if ("1".equals(parts[3]) && "*".equals(parts[4])) {
                    return String.format("每月 %02d:%02d", hour, minute);
                }
                if ("1".equals(parts[3]) && "1".equals(parts[4])) {
                    return String.format("每年 %02d:%02d", hour, minute);
                }
                if ("?".equals(parts[3]) && "*".equals(parts[4])) {
                    Matcher step = Pattern.compile("^0/(\\d+)$").matcher(parts[2]);
                    if (step.matches()) {
                        int intervalHours = Integer.parseInt(step.group(1));
                        return formatIntervalCronLabel(intervalHours, parts[5]);
                    }
                    return String.format("每周 %02d:%02d", hour, minute);
                }
            } catch (NumberFormatException ignored) {
                // fall through
            }
        }
        return expr.trim();
    }

    private static String formatIntervalCronLabel(int hours, String dowPart) {
        if (dowPart == null || dowPart.isBlank() || "*".equals(dowPart)) {
            return "每 " + hours + " 小时";
        }
        List<Integer> days = new ArrayList<>();
        for (String token : dowPart.split(",")) {
            Integer day = cronDowToIndex(token.trim().toUpperCase());
            if (day != null) {
                days.add(day);
            }
        }
        days.sort(Comparator.naturalOrder());
        if (days.isEmpty()) {
            return "每 " + hours + " 小时";
        }
        StringBuilder sb = new StringBuilder("每 ").append(hours).append(" 小时（");
        for (int i = 0; i < days.size(); i++) {
            if (i > 0) sb.append('、');
            sb.append(weekdayLabel(days.get(i)));
        }
        sb.append('）');
        return sb.toString();
    }

    private static Integer cronDowToIndex(String token) {
        return switch (token) {
            case "SUN" -> 0;
            case "MON" -> 1;
            case "TUE" -> 2;
            case "WED" -> 3;
            case "THU" -> 4;
            case "FRI" -> 5;
            case "SAT" -> 6;
            default -> null;
        };
    }

    private static String formatInterval(String expr) {
        if (expr == null || expr.isBlank()) {
            return "按间隔";
        }
        Matcher m = FIXED_DELAY.matcher(expr.trim());
        if (m.matches()) {
            long n = Long.parseLong(m.group(1));
            String unit = m.group(2) != null ? m.group(2).toLowerCase() : "m";
            if ("h".equals(unit) && n == 336) {
                return "双周";
            }
            return switch (unit) {
                case "s" -> "每 " + n + " 秒";
                case "h" -> "每 " + n + " 小时";
                default -> "每 " + n + " 分钟";
            };
        }
        return expr.trim();
    }

    private static List<Integer> weekdayList(Object raw) {
        List<Integer> list = new ArrayList<>();
        if (!(raw instanceof List<?> items)) {
            return list;
        }
        for (Object item : items) {
            if (item instanceof Number n) {
                int day = n.intValue();
                if (day >= 0 && day <= 6) {
                    list.add(day);
                }
            }
        }
        list.sort(Comparator.naturalOrder());
        return list;
    }

    private static String weekdayLabel(int day) {
        if (day >= 0 && day <= 6) {
            return WEEKDAY_LABELS[day];
        }
        return String.valueOf(day);
    }

    private static String stringValue(Object value) {
        return value instanceof String s ? s : null;
    }

    private static int intValue(Object value, int fallback) {
        if (value instanceof Number n) {
            return n.intValue();
        }
        return fallback;
    }
}
