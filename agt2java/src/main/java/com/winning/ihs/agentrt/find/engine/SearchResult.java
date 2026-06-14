package com.winning.ihs.agentrt.find.engine;

/**
 * 搜索结果 — 封装文档 + 评分。
 * <p>
 * 不可变对象，用于所有搜索算法的统一返回类型。
 */
public record SearchResult(SearchDocument document, double score) implements Comparable<SearchResult> {

    /**
     * 按评分降序排列（高分在前）。
     */
    @Override
    public int compareTo(SearchResult other) {
        return Double.compare(other.score, this.score);
    }

    @Override
    public String toString() {
        return "SearchResult{doc=" + document.getId() + ", score=" + String.format("%.4f", score) + "}";
    }
}
