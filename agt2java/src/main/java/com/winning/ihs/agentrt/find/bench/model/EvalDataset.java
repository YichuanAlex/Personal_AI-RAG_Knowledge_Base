package com.winning.ihs.agentrt.find.bench.model;

import com.winning.ihs.agentrt.find.model.SearchDocument;

import java.util.List;

/**
 * 评估数据集 — 场景 + 语料库 + 标注用例。
 */
public record EvalDataset(
        String scenario,
        int topK,
        List<SearchDocument> corpus,
        List<EvalCase> cases
) {
    public EvalDataset {
        topK = topK > 0 ? topK : 10;
        corpus = corpus != null ? List.copyOf(corpus) : List.of();
        cases = cases != null ? List.copyOf(cases) : List.of();
    }
}
