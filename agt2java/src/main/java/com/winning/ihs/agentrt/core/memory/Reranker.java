package com.winning.ihs.agentrt.core.memory;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.model.Memory;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * 搜索结果重排序器 — 与 TS memory/Reranker.ts 1:1 对应。
 * 对搜索结果进行二次排序以提升相关性，超越初始嵌入相似度排序。
 * 当前使用简单内容长度启发式策略（越短越聚焦），未来可替换为交叉编码器模型。
 */
public class Reranker {

    private static final Logger log =
            LoggerFactory.getLogger(Reranker.class);

    /**
     * 按相关性重排序结果 — 对应 TS Reranker.rerank()。
     * 当前使用简单关键词重叠启发式策略，未来可替换为交叉编码器模型。
     */
    public static List<Memory> rerank(List<Memory> results, String query) {
        if (results.size() <= 1) return results;

        // 启发式：按内容相关性排序（包含查询关键词 -> 得分更高）
        String lowerQuery = query.toLowerCase();
        return results.stream()
                .sorted(Comparator.comparingDouble(m -> {
                    double score = 0;
                    if (m.getContent() != null) {
                        String lowerContent = m.getContent().toLowerCase();
                        // 关键词重叠得分
                        for (String word : lowerQuery.split("\\s+")) {
                            if (lowerContent.contains(word)) score += 1;
                        }
                        // 惩罚过长内容（越短越聚焦）
                        score -= m.getContent().length() / 1000.0;
                    }
                    return -score; // 得分越高排在越前面
                }))
                .toList();
    }

    /**
     * 按最低相关性分数过滤结果 — 对应 TS Reranker.filterByScore()。
     * 使用关键词重叠评分：得分 = 匹配词数 / 查询总词数。
     */
    public static List<Memory> filterByScore(List<Memory> results, String query, double minScore) {
        if (results.isEmpty()) return results;

        return results.stream()
                .filter(m -> {
                    if (m.getContent() == null) return false;
                    String lowerContent = m.getContent().toLowerCase();
                    String[] queryWords = query.toLowerCase().split("\\s+");
                    if (queryWords.length == 0) return true;
                    int matches = 0;
                    for (String word : queryWords) {
                        if (lowerContent.contains(word)) matches++;
                    }
                    return (double) matches / queryWords.length >= minScore;
                })
                .toList();
    }

    /**
     * 计算单个记忆条目与查询的相关性得分。
     */
    public static double score(Memory memory, String query) {
        if (memory == null || memory.getContent() == null || query == null) return 0;
        String lowerContent = memory.getContent().toLowerCase();
        String[] queryWords = query.toLowerCase().split("\\s+");
        if (queryWords.length == 0) return 0;
        int matches = 0;
        for (String word : queryWords) {
            if (word.length() > 2 && lowerContent.contains(word)) matches++;
        }
        return (double) matches / queryWords.length;
    }
}