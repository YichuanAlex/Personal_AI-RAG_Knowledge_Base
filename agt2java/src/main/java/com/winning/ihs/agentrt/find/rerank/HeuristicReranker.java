package com.winning.ihs.agentrt.find.rerank;

import com.winning.ihs.agentrt.find.model.SearchDocument;
import com.winning.ihs.agentrt.find.model.SearchResult;
import com.winning.ihs.agentrt.find.scorer.KeywordOverlapScorer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 启发式重排器 — 提取自 memory/Reranker 的逻辑。
 * <p>
 * 使用关键词重叠评分 + 内容长度惩罚对结果重排。
 */
public class HeuristicReranker implements Reranker {

    private final KeywordOverlapScorer overlapScorer;

    public HeuristicReranker() {
        this(new KeywordOverlapScorer());
    }

    public HeuristicReranker(KeywordOverlapScorer overlapScorer) {
        this.overlapScorer = overlapScorer;
    }

    @Override
    public List<SearchResult> rerank(List<SearchResult> results, String query) {
        if (results == null || results.size() <= 1) {
            return results != null ? results : List.of();
        }

        List<String> tokens = query != null ? List.of(query.toLowerCase().split("\\s+")) : List.of();

        List<SearchResult> reranked = new ArrayList<>();
        for (SearchResult r : results) {
            SearchDocument doc = r.document();
            double overlapScore = overlapScorer.score(doc, query, tokens);
            // 保留原始分数的一部分 + 重叠分数
            double combined = r.score() * 0.5 + overlapScore * 0.5;
            reranked.add(new SearchResult(doc, combined));
        }

        reranked.sort(Comparator.naturalOrder());
        return reranked;
    }
}
