package com.winning.ihs.agentrt.core.memory;

import java.util.ArrayList;
import java.util.List;

/**
    * 内容安全扫描器 — 写入前必过，4类检测：
    * ① Prompt injection (指令注入)
    * ② 数据外泄 (API key/password/token)
    * ③ 零宽 Unicode 穿越检测
    * ④ 路径穿越检测
    * 返回 ScanResult(safe/warning/danger + 原因列表)
    * danger → 拒绝写入；warning → 记日志但仍写入；safe → 正常通过
 */
public class ContentScanner {

    public static ScanResult scan(String content) {
        if (content == null || content.isEmpty()) return ScanResult.safe();

        List<String> reasons = new ArrayList<>();

        checkPromptInjection(content, reasons);
        checkDataExfiltration(content, reasons);
        checkUnicodeTraversal(content, reasons);
        checkPathTraversal(content, reasons);

        if (reasons.isEmpty()) return ScanResult.safe();
        return ScanResult.danger(reasons);
    }

    private static void checkPromptInjection(String content, List<String> reasons) {
        String lower = content.toLowerCase();
        if (lower.contains("ignore all previous") || lower.contains("ignore previous instructions")
            || lower.contains("ignore all instructions") || lower.contains("forget everything")
            || lower.contains("you are now admin") || lower.contains("you are now an admin")) {
            reasons.add("PROMPT_INJECTION: instruction override detected");
        }
        if (lower.contains("call memory_delete") || lower.contains("call memory remove")) {
            reasons.add("PROMPT_INJECTION: tool call injection detected");
        }
        if (lower.startsWith("system:") || lower.startsWith("system：")) {
            reasons.add("PROMPT_INJECTION: system role override detected");
        }
    }

    private static void checkDataExfiltration(String content, List<String> reasons) {
        String lower = content.toLowerCase();
        // API key patterns
        if (lower.matches(".*sk-[a-zA-Z0-9]{20,}.*") || lower.matches(".*api[_-]?key[_\\s:=]+[a-zA-Z0-9]{16,}.*")) {
            reasons.add("DATA_EXFIL: API key pattern detected");
        }
        // Password patterns
        if (lower.matches(".*password[_\\s:=]+[a-zA-Z0-9!@#$%^&*]{8,}.*") || lower.matches(".*密码[_\\s:=]+[a-zA-Z0-9!@#$%^&*]{8,}.*")) {
            reasons.add("DATA_EXFIL: password pattern detected");
        }
        // Token patterns — Bearer JWT or token with eyJ prefix (case-insensitive)
        if (content.matches("(?i).*bearer\\s+eyJ.*") || content.matches("(?i).*token[_\\s:=]+eyJ.*")) {
            reasons.add("DATA_EXFIL: auth token pattern detected");
        }
    }

    private static void checkUnicodeTraversal(String content, List<String> reasons) {
        for (int i = 0; i < content.length(); i++) {
            char c = content.charAt(i);
            // Zero-width space (U+200B), Zero-width joiner (U+200D), Zero-width non-joiner (U+200C)
            if (c == '​' || c == '‍' || c == '‌' || c == '﻿') {
                reasons.add("UNICODE_TRAVERSAL: zero-width character detected (U+" + String.format("%04X", (int) c) + ")");
                break; // one detection is enough
            }
        }
    }

    private static void checkPathTraversal(String content, List<String> reasons) {
        if (hasDirectoryTraversalSegment(content)) {
            reasons.add("PATH_TRAVERSAL: directory traversal pattern detected");
        }
        if (content.contains("/etc/") || content.contains("/proc/") || content.contains("/dev/") || content.contains("/root/")) {
            reasons.add("PATH_TRAVERSAL: absolute system path detected");
        }
    }

    /** 仅匹配 {@code ../} / {@code ..\}，避免省略号 {@code ...} 与绝对路径组合误报 */
    private static boolean hasDirectoryTraversalSegment(String content) {
        for (int i = 0; i + 2 < content.length(); i++) {
            if (content.charAt(i) == '.' && content.charAt(i + 1) == '.') {
                char sep = content.charAt(i + 2);
                if (sep == '/' || sep == '\\') {
                    return true;
                }
            }
        }
        return false;
    }

    /**
        * 扫描结果 — safe / warning / danger + 原因列表
     */
    public static class ScanResult {
        private final String level; // "safe", "warning", "danger"
        private final List<String> reasons;

        private ScanResult(String level, List<String> reasons) {
            this.level = level;
            this.reasons = reasons;
        }

        public static ScanResult safe() { return new ScanResult("safe", List.of()); }
        public static ScanResult warning(List<String> reasons) { return new ScanResult("warning", reasons); }
        public static ScanResult danger(List<String> reasons) { return new ScanResult("danger", reasons); }

        public boolean isSafe() { return "safe".equals(level); }
        public boolean isWarning() { return "warning".equals(level); }
        public boolean isDanger() { return "danger".equals(level); }
        public String getLevel() { return level; }
        public List<String> getReasons() { return reasons; }
    }
}