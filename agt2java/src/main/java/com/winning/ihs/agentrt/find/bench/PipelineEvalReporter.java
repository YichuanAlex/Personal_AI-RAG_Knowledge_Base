package com.winning.ihs.agentrt.find.bench;

import com.winning.ihs.agentrt.find.bench.EvalMetrics;
import com.winning.ihs.agentrt.find.bench.EvalReport;
import com.winning.ihs.agentrt.find.bench.SearchPipelineMatrix;

/**
 * Search 管道评测报告 — 管道设计说明 + 策略对比 + P-OPT 结论。
 */
public class PipelineEvalReporter {

    public String toMarkdown(EvalReport report) {
        if (report == null || report.strategyResults().isEmpty()) {
            return "# Search Pipeline Benchmark Report\n\nNo results.\n";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("# Search Pipeline Benchmark Report\n\n");
        sb.append("**Scenario:** ").append(report.dataset().scenario()).append("\n\n");
        sb.append("**Corpus size:** ").append(report.dataset().corpus().size()).append("\n\n");
        sb.append("**Cases:** ").append(report.dataset().cases().size()).append("\n\n");
        sb.append("**TopK:** ").append(report.dataset().topK()).append("\n\n");

        appendPipelineDesign(sb);
        appendStrategyComparison(sb, report);
        appendProductionDefault(sb, report);
        appendBucketAnalysis(sb, report);
        appendPipelineLegend(sb);

        return sb.toString();
    }

    private void appendPipelineDesign(StringBuilder sb) {
        sb.append("## Pipeline Design (P-OPT)\n\n");
        sb.append("```\n");
        sb.append("Query → L0 IndexBuild → L1 Tokenize → L2 Expand\n");
        sb.append("     → L3 Recall (UNION + fallback) → L4 Rank → L5 Merge → L6 Rerank → L7 TopK\n");
        sb.append("```\n\n");
        sb.append("| Stage | P-OPT Config |\n");
        sb.append("|-------|-------------|\n");
        sb.append("| L0 IndexBuild | L0IndexBuilder + L1 tokenizer |\n");
        sb.append("| L1 Tokenize | L1CompositeTokenizer + L1JiebaTokenizer |\n");
        sb.append("| L2 Expand | L2QueryExpander + finder/{rest,mcp,tool,skill}.yaml |\n");
        sb.append("| L3 Recall | L3InvertedIndex.union + fallback 全量 |\n");
        sb.append("| L4 Rank | L4WeightedFieldScorer (场景 preset) |\n");
        sb.append("| L5 Merge | L5MergeStrategy |\n");
        sb.append("| L6 Rerank | L6HeuristicReranker |\n");
        sb.append("| L7 TopK | L7TopKSelector |\n\n");
    }

    private void appendStrategyComparison(StringBuilder sb, EvalReport report) {
        sb.append("## Strategy Comparison\n\n");
        sb.append("| Strategy | Hit@1 | MRR | NDCG@K | Recall@K | ZeroRate | P@K | p95(ms) | SearchScore |\n");
        sb.append("|----------|-------|-----|--------|----------|----------|-----|---------|----------|\n");

        for (EvalMetrics m : report.rankedByFindScore()) {
            sb.append(String.format("| %s | %.2f | %.2f | %.2f | %.2f | %.2f | %.2f | %.1f | **%.3f** |\n",
                    m.strategyName(),
                    m.hitAt1(), m.mrr(), m.ndcgAtK(), m.recallAtK(),
                    m.zeroRate(), m.precisionAtK(), m.searchP95Ms(), m.findScore()));
        }
        sb.append("\n");
    }

    private void appendProductionDefault(StringBuilder sb, EvalReport report) {
        EvalMetrics optimal = findStrategy(report, SearchPipelineMatrix.OPTIMAL_ID);
        EvalMetrics best = report.best();

        sb.append("## Production Default (P-OPT)\n\n");
        if (optimal == null) {
            sb.append("P-OPT metrics not found in this run.\n\n");
            return;
        }

        sb.append("Fixed production pipeline: **").append(SearchPipelineMatrix.OPTIMAL_ID).append("** ");
        sb.append("(same config as P3-Jieba-Expand-Union)\n\n");
        sb.append("| Metric | Value |\n|--------|-------|\n");
        sb.append(String.format("| Hit@1 | %.2f |\n", optimal.hitAt1()));
        sb.append(String.format("| MRR | %.2f |\n", optimal.mrr()));
        sb.append(String.format("| NDCG@K | %.2f |\n", optimal.ndcgAtK()));
        sb.append(String.format("| ZeroRate | %.2f |\n", optimal.zeroRate()));
        sb.append(String.format("| SearchScore | **%.3f** |\n", optimal.findScore()));
        sb.append(String.format("| p95 (ms) | %.1f |\n\n", optimal.searchP95Ms()));

        if (best != null && !SearchPipelineMatrix.OPTIMAL_ID.equals(best.strategyName())) {
            sb.append("> Matrix best: **").append(best.strategyName())
                    .append("** (SearchScore=").append(String.format("%.3f", best.findScore()))
                    .append("). CI binds to P-OPT for stability.\n\n");
        } else {
            sb.append("> P-OPT is the matrix best strategy.\n\n");
        }
    }

    private void appendBucketAnalysis(StringBuilder sb, EvalReport report) {
        sb.append("## Bucket Analysis (P-OPT)\n\n");
        EvalMetrics optimal = findStrategy(report, SearchPipelineMatrix.OPTIMAL_ID);
        if (optimal == null || optimal.bucketMetrics().isEmpty()) {
            sb.append("No bucket data.\n\n");
            return;
        }
        sb.append("| Tag | Count | Hit@1 | MRR | Recall@K |\n");
        sb.append("|-----|-------|-------|-----|----------|\n");
        optimal.bucketMetrics().forEach((tag, b) -> {
            if ("_all".equals(tag)) return;
            sb.append(String.format("| %s | %d | %.2f | %.2f | %.2f |\n",
                    tag, b.count(), b.hitAt1(), b.mrr(), b.recallAtK()));
        });
        sb.append("\n");
    }

    private void appendPipelineLegend(StringBuilder sb) {
        sb.append("## Pipeline Matrix Legend\n\n");
        sb.append("| ID | Tokenize | Expand | Recall | Rank | Merge |\n");
        sb.append("|----|----------|--------|--------|------|-------|\n");
        sb.append("| P0 | Legacy字级 | off | 全量 | Field | — |\n");
        sb.append("| P1 | Jieba | off | 全量 | Field | — |\n");
        sb.append("| P2 | Jieba | on | 全量 | Field | — |\n");
        sb.append("| P3 / **P-OPT** | Jieba | on | Union | Field | — |\n");
        sb.append("| P4 | Jieba | on | Intersect | Field | — |\n");
        sb.append("| P5 | Jieba | on | Union | BM25 | — |\n");
        sb.append("| P6 | Jieba | on | Union | Field+BM25 | RRF |\n");
        sb.append("| P7 | Jieba | on | Union | Field+BM25 | RRF+Rerank |\n");
        sb.append("| P8 | Jieba | off | Union | Field | — |\n");
        sb.append("| P9 | Legacy | on | Union | Field | — |\n\n");
    }

    private static EvalMetrics findStrategy(EvalReport report, String name) {
        return report.strategyResults().stream()
                .filter(m -> name.equals(m.strategyName()))
                .findFirst()
                .orElse(null);
    }
}
