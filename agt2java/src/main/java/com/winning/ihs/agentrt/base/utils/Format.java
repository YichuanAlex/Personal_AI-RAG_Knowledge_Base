package com.winning.ihs.agentrt.base.utils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/**
 * 面向 UI 的时长等格式化工具（人类可读字符串）。
 * Mirrors TS Format.ts 1:1.
 */
public class Format {

    private static final Logger log = LoggerFactory.getLogger(Format.class);

    /**
     * 将秒数格式化为简短英文描述（如 `1m 30s`、`~2 days`）。
     *
     * @param secs 秒；<=0 时返回空字符串
     */
    public static String formatDuration(long secs) {
        if (secs <= 0) return "";
        if (secs < 60) return secs + "s";
        if (secs < 3600) {
            long mins = secs / 60;
            long remaining = secs % 60;
            return remaining > 0 ? mins + "m " + remaining + "s" : mins + "m";
        }
        if (secs < 86400) {
            long hours = secs / 3600;
            long remaining = (secs % 3600) / 60;
            return remaining > 0 ? hours + "h " + remaining + "m" : hours + "h";
        }
        if (secs < 604800) {
            long days = secs / 86400;
            return days == 1 ? "~1 day" : "~" + days + " days";
        }
        long weeks = secs / 604800;
        return weeks == 1 ? "~1 week" : "~" + weeks + " weeks";
    }

    /** 便捷别名：duration = formatDuration（对齐 TS export const formatDuration = Format.duration） */
    public static String duration(long secs) {
        return formatDuration(secs);
    }
}