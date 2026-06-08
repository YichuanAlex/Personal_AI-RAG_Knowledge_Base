package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.model.Memory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
    * 文件模式关键词搜索策略 — 搜索 content + description 字段
    * FileMemoryStore 的 search 降级实现
 */
public class FileKeywordStrategy {

    /**
        * 在给定记忆列表中搜索匹配关键词的条目
        * 匹配规则：content 或 description 包含查询词
     */
    public List<Memory> search(String query, List<Memory> memories, int maxResults, double minScore) {
        if (query == null || query.isBlank() || memories == null || memories.isEmpty()) {
            return List.of();
        }

        String[] terms = query.toLowerCase().split("\\s+");
        List<Memory> scored = new ArrayList<>();

        for (Memory m : memories) {
            double score = computeScore(m, terms);
            if (score >= minScore) {
                scored.add(m);
            }
        }

        scored.sort(Comparator.comparingDouble(m -> -computeScore(m, terms)));

        if (scored.size() <= maxResults) return scored;
        return scored.subList(0, maxResults);
    }

    private double computeScore(Memory m, String[] terms) {
        double score = 0;
        String content = m.getContent() != null ? m.getContent().toLowerCase() : "";
        String description = m.getDescription() != null ? m.getDescription().toLowerCase() : "";

        for (String term : terms) {
            if (term.length() <= 2) continue;
            boolean hitContent = content.contains(term);
            boolean hitDesc = description.contains(term);
            if (hitContent) score += 1.0;
            if (hitDesc) score += 0.8;
        }
        return terms.length > 0 ? score / terms.length : 0;
    }
}