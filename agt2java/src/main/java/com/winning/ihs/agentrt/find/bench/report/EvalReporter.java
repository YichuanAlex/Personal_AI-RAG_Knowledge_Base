package com.winning.ihs.agentrt.find.bench.report;

import com.winning.ihs.agentrt.find.bench.model.EvalMetrics;
import com.winning.ihs.agentrt.find.bench.model.EvalReport;

/**
 * 评估报告生成器 — 输出 Markdown 格式对比表。
 */
public class EvalReporter {

    public String toMarkdown(EvalReport report) {
        if (report == null || report.strategyResults().isEmpty()) {
            return "# Find Benchmark Report\n\nNo results.\n";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("# Find Benchmark Report\n\n");
        sb.append("**Scenario:** ").append(report.dataset().scenario()).append("\n\n");
        sb.append("**Corpus size:** ").append(report.dataset().corpus().size()).append("\n\n");
        sb.append("**Cases:** ").append(report.dataset().cases().size()).append("\n\n");
        sb.append("**TopK:** ").append(report.dataset().topK()).append("\n\n");

        sb.append("## Strategy Comparison\n\n");
        sb.append("| Strategy | Hit@1 | MRR | NDCG@K | Recall@K | ZeroRate | P@K | p95(ms) | FindScore |\n");
        sb.append("|----------|-------|-----|--------|----------|----------|-----|---------|----------|\n");

        for (EvalMetrics m : report.rankedByFindScore()) {
            sb.append(String.format("| %s | %.2f | %.2f | %.2f | %.2f | %.2f | %.2f | %.1f | **%.3f** |\n",
                    m.strategyName(),
                    m.hitAt1(), m.mrr(), m.ndcgAtK(), m.recallAtK(),
                    m.zeroRate(), m.precisionAtK(), m.searchP95Ms(), m.findScore()));
        }

        EvalMetrics best = report.best();
        if (best != null) {
            sb.append("\n## Recommendation\n\n");
            sb.append("Best strategy: **").append(best.strategyName()).append("**");
            sb.append(" (FindScore=").append(String.format("%.3f", best.findScore())).append(")\n");
        }

        sb.append("\n## Bucket Analysis\n\n");
        for (EvalMetrics m : report.strategyResults()) {
            if (m.bucketMetrics().isEmpty()) continue;
            sb.append("### ").append(m.strategyName()).append("\n\n");
            sb.append("| Tag | Count | Hit@1 | MRR | Recall@K |\n");
            sb.append("|-----|-------|-------|-----|----------|\n");
            m.bucketMetrics().forEach((tag, b) -> {
                if ("_all".equals(tag)) return;
                sb.append(String.format("| %s | %d | %.2f | %.2f | %.2f |\n",
                        tag, b.count(), b.hitAt1(), b.mrr(), b.recallAtK()));
            });
            sb.append("\n");
        }

        sb.append("## Improvement Hints\n\n");
        appendHints(sb, report);

        return sb.toString();
    }

    private void appendHints(StringBuilder sb, EvalReport report) {
        EvalMetrics a1 = findStrategy(report, "A1");
        EvalMetrics a4 = findStrategy(report, "A4");
        EvalMetrics a3 = findStrategy(report, "A3");

        if (a1 != null && a4 != null && a4.findScore() > a1.findScore() + 0.05) {
            sb.append("- Hybrid (A4) 显著优于纯字段匹配 (A1)，建议迁移到 HybridPipeline + RRF。\n");
        }
        if (a3 != null && a1 != null && a3.mrr() > a1.mrr() + 0.1) {
            sb.append("- BM25 在 MRR 上优于字段匹配，同义词/稀有词场景受益明显。\n");
        }

        EvalMetrics.BucketMetrics synonym = bucket(report, "synonym");
        if (synonym != null && synonym.recallAtK() < 0.5) {
            sb.append("- `synonym` 分桶 Recall@K 偏低，建议增加 Query 同义词扩展或启用 BM25/Hybrid。\n");
        }

        EvalMetrics.BucketMetrics chinese = bucket(report, "chinese_mixed");
        if (chinese != null && chinese.hitAt1() < 0.6) {
            sb.append("- `chinese_mixed` 分桶 Hit@1 偏低，建议优化中文分词（先整词后拆字）。\n");
        }

        EvalMetrics a2 = findStrategy(report, "A2");
        if (a1 != null && a2 != null && a2.searchP95Ms() < a1.searchP95Ms() * 0.5) {
            sb.append("- 倒排索引 (A2) 延迟显著低于全量扫描 (A1)，大规模语料建议默认启用 index。\n");
        }
    }

    private static EvalMetrics findStrategy(EvalReport report, String prefix) {
        return report.strategyResults().stream()
                .filter(m -> m.strategyName().startsWith(prefix))
                .findFirst()
                .orElse(null);
    }

    private static EvalMetrics.BucketMetrics bucket(EvalReport report, String tag) {
        for (EvalMetrics m : report.strategyResults()) {
            EvalMetrics.BucketMetrics b = m.bucketMetrics().get(tag);
            if (b != null) return b;
        }
        return null;
    }
}
