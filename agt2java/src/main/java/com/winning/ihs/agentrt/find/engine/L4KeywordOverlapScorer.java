package com.winning.ihs.agentrt.find.engine;

import com.winning.ihs.agentrt.find.engine.SearchDocument;

import java.util.List;

/**
 * 关键词重叠评分器 — 提取自 memory/L7Reranker 的启发式评分逻辑。
 * <p>
 * 评分 = 匹配词数 / 查询总词数，可选内容长度惩罚。
 */
public class L4KeywordOverlapScorer implements L4Scorer {

    private final int minTokenLength;
    private final double lengthPenaltyFactor;
    private final boolean useTextField;

    public L4KeywordOverlapScorer() {
        this(3, 1.0 / 1000.0, true);
    }

    public L4KeywordOverlapScorer(int minTokenLength, double lengthPenaltyFactor, boolean useTextField) {
        this.minTokenLength = minTokenLength;
        this.lengthPenaltyFactor = lengthPenaltyFactor;
        this.useTextField = useTextField;
    }

    @Override
    public double score(SearchDocument document, String query, List<String> tokens) {
        if (document == null) return 0;

        String content = useTextField ? document.getText() : null;
        if (content == null || content.isEmpty()) return 0;

        String lowerContent = content.toLowerCase();
        List<String> queryTokens = tokens != null && !tokens.isEmpty()
                ? tokens
                : splitQuery(query);

        if (queryTokens.isEmpty()) return 0;

        int matches = 0;
        for (String token : queryTokens) {
            if (token.length() >= minTokenLength && lowerContent.contains(token)) {
                matches++;
            }
        }

        double score = (double) matches / queryTokens.size();
        if (lengthPenaltyFactor > 0) {
            score -= content.length() * lengthPenaltyFactor;
        }
        return Math.max(0, score);
    }

    /**
     * 按最低分数过滤 — 对应 L7Reranker.filterByScore()。
     */
    public boolean passesThreshold(SearchDocument document, String query, List<String> tokens, double minScore) {
        return score(document, query, tokens) >= minScore;
    }

    private static List<String> splitQuery(String query) {
        if (query == null || query.isBlank()) return List.of();
        return List.of(query.toLowerCase().split("\\s+"));
    }
}
