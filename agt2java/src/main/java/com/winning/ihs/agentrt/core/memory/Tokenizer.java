package com.winning.ihs.agentrt.core.memory;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import java.util.Map;

/**
 * 令牌估算器 — 与 TS memory/Tokenizer.ts 1:1 对应。
 *
 * TS Tokenizer 估算令牌数量用于记忆预算管理：
 * - 使用字符/单词比例近似估算令牌数
 * - 用于预置令牌预算和内容截断
 *
 * Java 版：纯静态方法，无 DI、无 Spring 注解。
 */
public class Tokenizer {

    private static final Logger log =
            LoggerFactory.getLogger(Tokenizer.class);

    /** 每令牌平均字符数（混合语言粗略估算） */
    public static final int CHARS_PER_TOKEN = 3;

    /**
     * 估算文本令牌数 — 对应 TS Tokenizer.estimateTokens()。
     */
    public static int estimateTokens(String text) {
        if (text == null || text.isEmpty()) return 0;
        return text.length() / CHARS_PER_TOKEN;
    }

    /**
     * 截断文本到指定令牌数 — 对应 TS Tokenizer.truncateToTokens()。
     */
    public static String truncateToTokens(String text, int maxTokens) {
        if (text == null) return null;
        int maxChars = maxTokens * CHARS_PER_TOKEN;
        if (text.length() <= maxChars) return text;
        return text.substring(0, maxChars) + "...";
    }

    /**
     * 检查文本是否超出令牌预算 — 对应 TS Tokenizer。
     */
    public static boolean exceedsBudget(String text, int tokenBudget) {
        return estimateTokens(text) > tokenBudget;
    }
}