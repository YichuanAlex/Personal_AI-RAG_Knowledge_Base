package com.winning.ihs.agentrt.find.engine;

import com.winning.ihs.agentrt.find.engine.SearchDocument;
import com.winning.ihs.agentrt.find.engine.SearchResult;
import com.winning.ihs.agentrt.find.engine.L4KeywordOverlapScorer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 启发式重排器 — 提取自 memory/L7Reranker 的逻辑。
 * <p>
 * 使用关键词重叠评分 + 内容长度惩罚对结果重排。
 */
public class L7HeuristicReranker implements L7Reranker {

    private final L4KeywordOverlapScorer overlapScorer;
    private final L1Tokenizer tokenizer;

    public L7HeuristicReranker() {
        this(new L4KeywordOverlapScorer(), null);
    }

    public L7HeuristicReranker(L4KeywordOverlapScorer overlapScorer) {
        this(overlapScorer, null);
    }

    public L7HeuristicReranker(L1Tokenizer tokenizer) {
        this(new L4KeywordOverlapScorer(), tokenizer);
    }

    public L7HeuristicReranker(L4KeywordOverlapScorer overlapScorer, L1Tokenizer tokenizer) {
        this.overlapScorer = overlapScorer;
        this.tokenizer = tokenizer;
    }

    @Override
    public List<SearchResult> rerank(List<SearchResult> results, String query) {
        if (results == null || results.size() <= 1) {
            return results != null ? results : List.of();
        }

        List<String> tokens;
        if (tokenizer != null && query != null) {
            tokens = tokenizer.tokenize(query);
        } else {
            tokens = query != null ? List.of(query.toLowerCase().split("\\s+")) : List.of();
        }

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
