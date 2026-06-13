package com.winning.ihs.agentrt.find.bench.model;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 单条评估用例 — query + 期望召回的文档 id。
 */
public record EvalCase(
        String id,
        String query,
        List<String> relevant,
        List<String> partial,
        List<String> negative,
        List<String> tags
) {
    public EvalCase {
        relevant = relevant != null ? List.copyOf(relevant) : List.of();
        partial = partial != null ? List.copyOf(partial) : List.of();
        negative = negative != null ? List.copyOf(negative) : List.of();
        tags = tags != null ? List.copyOf(tags) : List.of();
    }

    /** 构建 id → 相关性分值（relevant=1.0, partial=0.5, 其余=0） */
    public Map<String, Double> relevanceGrades() {
        java.util.HashMap<String, Double> grades = new java.util.HashMap<>();
        for (String id : relevant) {
            grades.put(id, 1.0);
        }
        for (String id : partial) {
            grades.putIfAbsent(id, 0.5);
        }
        return Collections.unmodifiableMap(grades);
    }
}
