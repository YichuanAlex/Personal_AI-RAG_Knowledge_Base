package com.winning.ihs.agentrt.base.utils;

import java.security.SecureRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
    * ID generator
    * Methods: ascending, descending, schema, create, timestamp
    * Constants: PREFIXES map, LENGTH=26
    * ID format: {prefix}_{12-hex-chars}{14-base62-chars} = prefix + "_" + 26 chars total
 */
public class Identifier {

    // ===== 前缀映射表 =====

    private static final String[][] PREFIXES = {
        {"session", "ses"},
        {"message", "msg"},
        {"permission", "per"},
        {"question", "que"},
        {"plugin_submission", "pls"},
        {"user", "usr"},
        {"part", "prt"},
        {"pty", "pty"},
        {"tool", "tool"},
        {"surface", "sur"},
    };

    // ===== 常量 =====

    private static final int LENGTH = 26; // ID 总长度
    private static final String BASE62 = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"; // Base62 字符集

    // ===== 可变静态状态 =====

    private static final AtomicLong lastTimestamp = new AtomicLong(0); // 上次生成 ID 的时间戳
    private static final AtomicInteger counter = new AtomicInteger(0); // 同一毫秒内的计数器
    private static final SecureRandom random = new SecureRandom(); // 安全随机数生成器

    // ===== schema (

    /**
        * Returns a validation pattern string for the given prefix
     */
    public static String schema(String prefix) {
        String shortPrefix = getShortPrefix(prefix);
        return "^" + shortPrefix + "_";
    }

    // ===== ascending (

    /**
        * Generate an ascending (time-ordered) ID, or validate an existing one
     */
    public static String ascending(String prefix) {
        return create(prefix, false);
    }

    public static String ascending(String prefix, String given) {
        return generateID(prefix, false, given);
    }

    // ===== descending (

    /**
        * Generate a descending (reverse-time-ordered) ID, or validate an existing one
     */
    public static String descending(String prefix) {
        return create(prefix, true);
    }

    public static String descending(String prefix, String given) {
        return generateID(prefix, true, given);
    }

    // ===== create (

    /**
        * Core ID generation logic
     */
    public static String create(String prefix, boolean descending) {
        return create(prefix, descending, System.currentTimeMillis());
    }

    public static String create(String prefix, boolean descending, long timestamp) {
        String shortPrefix = getShortPrefix(prefix);

        long currentTimestamp = timestamp;

        // Mirror TS: if currentTimestamp !== lastTimestamp, reset counter
        long last = lastTimestamp.get();
        if (currentTimestamp != last) {
            lastTimestamp.set(currentTimestamp);
            counter.set(0);
        }

        // Increment counter (always at least 1)
        int cnt = counter.incrementAndGet();

        // Compute now = BigInt(timestamp) * 0x1000 + counter
        long now = currentTimestamp * 0x1000L + cnt;

        // If descending, bitwise NOT (
        if (descending) {
            now = ~now;
        }

        // Pack now into 6 bytes (48 bits)
        StringBuilder hex = new StringBuilder(12);
        for (int i = 0; i < 6; i++) {
            int byteVal = (int) ((now >> (40 - 8 * i)) & 0xff);
            hex.append(String.format("%02x", byteVal));
        }

        // Random base62 suffix (
        int prefixLen = shortPrefix.length() + 1; // prefix + "_"
        int randomLen = LENGTH - prefixLen - 12;
        String randomPart = randomBase62(Math.max(0, randomLen));

        return shortPrefix + "_" + hex + randomPart;
    }

    // ===== timestamp (

    /**
        * Parse an ascending ID back to the original millisecond timestamp
        * Only works for ascending IDs, not descending ones
     */
    public static long timestamp(String id) {
        int underscoreIdx = id.indexOf('_');
        if (underscoreIdx < 0) return 0;

        String hexPart = id.substring(underscoreIdx + 1, underscoreIdx + 1 + 12);
        long now = 0;
        for (int i = 0; i < 6; i++) {
            String byteStr = hexPart.substring(i * 2, i * 2 + 2);
            int byteVal = Integer.parseInt(byteStr, 16);
            now = (now << 8) | byteVal;
        }

        // Divide by 0x1000 to recover timestamp
        return now / 0x1000L;
    }

    // ===== 私有辅助方法 =====

    /** 生成或验证指定前缀和排序方向的 ID */
    private static String generateID(String prefix, boolean descending, String given) {
        if (given != null && !given.isEmpty()) {
            String shortPrefix = getShortPrefix(prefix);
            if (!given.startsWith(shortPrefix + "_")) {
                throw new IllegalArgumentException(
                        "ID '" + given + "' does not match prefix '" + shortPrefix + "'");
            }
            return given;
        }
        return create(prefix, descending);
    }

    /** 根据全名前缀获取短前缀 */
    private static String getShortPrefix(String prefix) {
        for (String[] entry : PREFIXES) {
            if (entry[0].equals(prefix)) return entry[1];
        }
        throw new IllegalArgumentException("Unknown prefix: " + prefix);
    }

    /**
        * Generate random base62 string
     */
    private static String randomBase62(int length) {
        StringBuilder sb = new StringBuilder(length);
        byte[] bytes = new byte[length];
        random.nextBytes(bytes);
        for (int i = 0; i < length; i++) {
            sb.append(BASE62.charAt(Math.abs(bytes[i] % 62)));
        }
        return sb.toString();
    }
}