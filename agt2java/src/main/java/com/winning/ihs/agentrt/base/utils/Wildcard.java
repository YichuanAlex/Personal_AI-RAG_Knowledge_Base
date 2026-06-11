package com.winning.ihs.agentrt.base.utils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 类 shell 的通配符匹配（`*` / `?`）与模式表路由。
 * Mirrors TS Wildcard.ts 1:1.
 */
public class Wildcard {

    private static final Logger log = LoggerFactory.getLogger(Wildcard.class);

    /**
     * 全串匹配：`pattern` 中 `*`、`?` 按通配语义，其余字符转义为正则。
     */
    public static boolean match(String str, String pattern) {
        String escaped = pattern
                .replaceAll("[.+^${}()|\\[\\]\\\\]", "\\\\$0")
                .replace("*", ".*")
                .replace("?", ".");

        // 模式以 " *" 结尾时，尾部空格+通配变为可选，使 "ls *" 同时匹配 "ls" 与 "ls -la"
        if (escaped.endsWith(" .*")) {
            escaped = escaped.substring(0, escaped.length() - 3) + "( .*)?";
        }

        return Pattern.compile("^" + escaped + "$", Pattern.DOTALL).matcher(str).matches();
    }

    /**
     * 在按模式键长、字典序排序后的表中，找到最后一个仍匹配 `input` 的值（后者覆盖前者）。
     */
    public static Object all(String input, Map<String, Object> patterns) {
        List<Map.Entry<String, Object>> sorted = new ArrayList<>(patterns.entrySet());
        sorted.sort(Comparator
                .comparingInt((Map.Entry<String, Object> e) -> e.getKey().length())
                .thenComparing(Map.Entry::getKey));

        Object result = null;
        for (Map.Entry<String, Object> entry : sorted) {
            if (match(input, entry.getKey())) {
                result = entry.getValue();
            }
        }
        return result;
    }

    /**
     * 头词与尾词序列的结构化匹配：首段对 `head`，其余对 `tail` 逐项或 `*` 吞段。
     */
    public static Object allStructured(StructuredInput input, Map<String, Object> patterns) {
        List<Map.Entry<String, Object>> sorted = new ArrayList<>(patterns.entrySet());
        sorted.sort(Comparator
                .comparingInt((Map.Entry<String, Object> e) -> e.getKey().length())
                .thenComparing(Map.Entry::getKey));

        Object result = null;
        for (Map.Entry<String, Object> entry : sorted) {
            String[] parts = entry.getKey().split("\\s+");
            if (!match(input.head, parts[0])) continue;
            if (parts.length == 1 || matchSequence(input.tail, removeFirst(parts))) {
                result = entry.getValue();
            }
        }
        return result;
    }

    private static boolean matchSequence(String[] items, String[] patterns) {
        if (patterns.length == 0) return true;
        String pattern = patterns[0];
        String[] rest = removeFirst(patterns);
        if (pattern.equals("*")) return matchSequence(items, rest);
        for (int i = 0; i < items.length; i++) {
            if (match(items[i], pattern) && matchSequence(subarray(items, i + 1), rest)) {
                return true;
            }
        }
        return false;
    }

    private static String[] removeFirst(String[] arr) {
        String[] result = new String[arr.length - 1];
        System.arraycopy(arr, 1, result, 0, arr.length - 1);
        return result;
    }

    private static String[] subarray(String[] arr, int start) {
        if (start >= arr.length) return new String[0];
        String[] result = new String[arr.length - start];
        System.arraycopy(arr, start, result, 0, arr.length - start);
        return result;
    }

    // ===== Structured input type =====

    public static class StructuredInput {
        public final String head;
        public final String[] tail;

        public StructuredInput(String head, String[] tail) {
            this.head = head;
            this.tail = tail;
        }
    }
}