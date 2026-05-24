package com.winning.ihs.agentrt.base.utils;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/**
 * AgentRT 时间戳格式 — 与 TS db_tables CHAR(19) 及 8082 库展示一致：{@code yyyy-MM-dd HH:mm:ss}（Asia/Shanghai）。
 */
public final class AgentRtTime {
    public static final String PATTERN = "yyyy-MM-dd HH:mm:ss";
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern(PATTERN);
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private AgentRtTime() {
    }

    /** 毫秒时间戳 → CHAR(19) 字符串；null 返回 null。 */
    public static String format(Long epochMillis) {
        if (epochMillis == null) {
            return null;
        }
        return Instant.ofEpochMilli(epochMillis).atZone(ZONE).format(FORMATTER);
    }

    /** CHAR(19) 或历史 13 位毫秒字符串 → 毫秒；无法解析返回 null。 */
    public static Long parse(String value) {
        if (value == null) {
            return null;
        }
        String s = value.trim();
        if (s.isEmpty()) {
            return null;
        }
        if (s.matches("\\d{13}")) {
            return Long.parseLong(s);
        }
        if (s.matches("\\d{10}")) {
            return Long.parseLong(s) * 1000L;
        }
        try {
            return LocalDateTime.parse(s, FORMATTER).atZone(ZONE).toInstant().toEpochMilli();
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    public static long nowMillis() {
        return System.currentTimeMillis();
    }

    public static String nowFormatted() {
        return format(nowMillis());
    }
}
