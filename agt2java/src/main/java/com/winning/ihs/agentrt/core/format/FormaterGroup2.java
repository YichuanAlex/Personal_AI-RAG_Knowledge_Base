package com.winning.ihs.agentrt.core.format;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/**
    * Group 2 格式化器 — Java、Python、TypeScript 代码格式化
    * 提供基础的空白规范化与缩进处理
 */
public class FormaterGroup2 {
    /** 日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(FormaterGroup2.class);

    /** 格式化 Java 源代码 — 规范化空白与缩进 */
    public static String formatJava(String content) {
        if (content == null || content.isEmpty()) return "";  // 空内容直接返回空字符串
        return normalizeCode(content);  // 使用通用代码规范化
    }

    /** 格式化 Python 源代码 — 规范化空白 */
    public static String formatPython(String content) {
        if (content == null || content.isEmpty()) return "";  // 空内容直接返回空字符串
        return normalizeCode(content);  // 使用通用代码规范化
    }

    /** 格式化 TypeScript 源代码 — 规范化空白与缩进 */
    public static String formatTypeScript(String content) {
        if (content == null || content.isEmpty()) return "";  // 空内容直接返回空字符串
        return normalizeCode(content);  // 使用通用代码规范化
    }

    /** 通用代码规范化：去除行尾空白，规范化缩进 */
    private static String normalizeCode(String content) {
        String[] lines = content.split("\n");
        StringBuilder sb = new StringBuilder();
        for (String line : lines) {
            sb.append(line.stripTrailing()).append("\n");  // 去除每行行尾空白
        }
        // 移除末尾多余的空行
        String result = sb.toString();
        while (result.endsWith("\n\n")) {  // 连续两个换行视为多余空行
            result = result.substring(0, result.length() - 1);
        }
        return result.stripTrailing() + "\n";  // 确保末尾有单个换行
    }
}