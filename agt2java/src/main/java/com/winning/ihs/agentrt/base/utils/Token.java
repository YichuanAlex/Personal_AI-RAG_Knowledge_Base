package com.winning.ihs.agentrt.base.utils;

/**
     * Token 估算 — 对齐 TS Token.ts 1:1。
     *
     * 方法：estimate(input) — 粗略 token 数 = max(0, round(length / 4))
     * 常量：CHARS_PER_TOKEN = 4（每 4 个字符约 1 个 token）
     */
public class Token {

    private static final int CHARS_PER_TOKEN = 4; // 每 4 个字符约等于 1 个 token

    /**
     * 估算字符串的 token 数量 — 对齐 TS Token.estimate(input)。
     * 公式：Math.max(0, Math.round(input.length / 4))。
     */
    public static int estimate(String input) {
        if (input == null || input.isEmpty()) return 0;
        return Math.max(0, Math.round((float) input.length() / CHARS_PER_TOKEN));
    }
}