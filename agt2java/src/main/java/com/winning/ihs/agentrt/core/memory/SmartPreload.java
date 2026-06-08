package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.model.Memory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
    * SmartPreload 智能注入 — Phase 5-1
    * 侧查询筛选≤5条→精召回→格式化注入；alreadySurfaced去重
 */
public class SmartPreload {

    private static final int MAX_ENTRIES = 5;

    /** 按 decayed confidence 排序取 Top K — 优先展示衰减后仍有价值的记忆 */
    public static List<Memory> selectTopK(List<Memory> candidates, int k) {
        if (candidates == null || candidates.isEmpty()) return List.of();
        return candidates.stream()
            .sorted(Comparator.comparingDouble(m -> -(ConfidenceCalculator.decay(m))))
            .limit(k)
            .collect(Collectors.toList());
    }

    /** 去重 — 移除 alreadySurfaced 中已出现过的 path */
    public static List<Memory> dedup(List<Memory> candidates, List<String> alreadySurfaced) {
        if (alreadySurfaced == null || alreadySurfaced.isEmpty()) return candidates;
        return candidates.stream()
            .filter(m -> !alreadySurfaced.contains(m.getPath()))
            .collect(Collectors.toList());
    }

    /** 格式化注入 — 带 StaleValidator 标注 */
    public static String format(List<Memory> entries) {
        return format(entries, Integer.MAX_VALUE);
    }

    /** 格式化注入 — 带 token 预算 */
    public static String format(List<Memory> entries, int tokenBudget) {
        if (entries == null || entries.isEmpty()) return "";

        StringBuilder sb = new StringBuilder();
        sb.append("<smart_preload>\n");
        sb.append("Relevant memories injected automatically:\n\n");

        int estimatedChars = 0;
        int charBudget = tokenBudget * 3; // rough char-to-token ratio

        for (Memory m : entries) {
            String type = m.getTypeString() != null ? m.getTypeString() : "PROJECT_FACT";
            long ageMs = m.getUpdatedAt() != null ? System.currentTimeMillis() - m.getUpdatedAt() : 0;
            long ageDays = ageMs / (24 * 60 * 60 * 1000);
            double conf = ConfidenceCalculator.decay(m);

            String annotation = StaleValidator.formatAnnotation(type, String.valueOf(ageDays), conf);
            String entry = "- " + annotation + " [" + m.getPath() + "] " + m.getContent() + "\n";

            if (estimatedChars + entry.length() > charBudget) break;
            sb.append(entry);
            estimatedChars += entry.length();
        }

        sb.append("</smart_preload>");
        return sb.toString();
    }
}