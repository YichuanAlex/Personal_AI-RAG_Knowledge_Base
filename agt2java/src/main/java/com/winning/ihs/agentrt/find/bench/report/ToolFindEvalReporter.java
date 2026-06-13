package com.winning.ihs.agentrt.find.bench.report;

import com.winning.ihs.agentrt.find.bench.model.EvalMetrics;
import com.winning.ihs.agentrt.find.bench.model.EvalReport;

/**
 * MCP / CLI / Skill 生产接入评测报告 — Legacy vs P-OPT。
 */
public class ToolFindEvalReporter {

    private final String toolLabel;

    public ToolFindEvalReporter(String toolLabel) {
        this.toolLabel = toolLabel;
    }

    public String toMarkdown(EvalReport report) {
        if (report == null || report.strategyResults().isEmpty()) {
            return "# " + toolLabel + " Find Integration Report\n\nNo results.\n";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("# ").append(toolLabel).append(" Find Integration Report\n\n");
        sb.append("**Scenario:** ").append(report.dataset().scenario()).append("\n\n");
        sb.append("**Corpus size:** ").append(report.dataset().corpus().size()).append("\n\n");
        sb.append("**Cases:** ").append(report.dataset().cases().size()).append("\n\n");

        sb.append("## 生产接入说明\n\n");
        sb.append("`").append(toolLabel.toLowerCase()).append("_search` 已切换为 find **P-OPT** 管道：\n\n");
        sb.append("Jieba 分词 → QueryExpander → InvertedIndex.union → 场景 Scorer → TopK\n\n");

        appendComparison(sb, report);
        appendImprovementHints(sb, report);

        return sb.toString();
    }

    private void appendComparison(StringBuilder sb, EvalReport report) {
        sb.append("## Legacy vs P-OPT\n\n");
        sb.append("| Strategy | Hit@1 | MRR | NDCG@K | ZeroRate | FindScore | p95(ms) |\n");
        sb.append("|----------|-------|-----|--------|----------|-----------|--------|\n");
        for (EvalMetrics m : report.rankedByFindScore()) {
            sb.append(String.format("| %s | %.2f | %.2f | %.2f | %.2f | **%.3f** | %.1f |\n",
                    m.strategyName(), m.hitAt1(), m.mrr(), m.ndcgAtK(),
                    m.zeroRate(), m.findScore(), m.searchP95Ms()));
        }
        sb.append("\n");

        EvalMetrics legacy = findLegacy(report);
        EvalMetrics opt = findOpt(report);
        if (legacy != null && opt != null) {
            sb.append("### 提升幅度（P-OPT vs Legacy）\n\n");
            sb.append(String.format("- Hit@1: %.2f → **%.2f** (+%.0f%%)\n",
                    legacy.hitAt1(), opt.hitAt1(), (opt.hitAt1() - legacy.hitAt1()) * 100));
            sb.append(String.format("- MRR: %.2f → **%.2f**\n", legacy.mrr(), opt.mrr()));
            sb.append(String.format("- 零结果率: %.2f → **%.2f**\n", legacy.zeroRate(), opt.zeroRate()));
            sb.append(String.format("- FindScore: %.3f → **%.3f**\n\n", legacy.findScore(), opt.findScore()));
        }
    }

    private void appendImprovementHints(StringBuilder sb, EvalReport report) {
        sb.append("## 是否还需改进\n\n");
        EvalMetrics opt = findOpt(report);
        if (opt == null) {
            sb.append("无 P-OPT 结果。\n");
            return;
        }

        if (opt.hitAt1() >= 0.9 && opt.zeroRate() <= 0.1) {
            sb.append("- **当前 P-OPT 在 golden set 上已达标**，优先扩大 golden 覆盖真实 catalog。\n");
        } else {
            sb.append("- P-OPT 未达标，建议补 `tool-search.yaml` 同义词或场景专用 user dict。\n");
        }

        EvalMetrics.BucketMetrics chinese = opt.bucketMetrics().get("chinese_mixed");
        if (chinese != null && chinese.hitAt1() < 0.75) {
            sb.append("- `chinese_mixed` 分桶偏弱，补充中文描述/标签映射到 yaml。\n");
        }
    }

    private EvalMetrics findLegacy(EvalReport report) {
        return report.strategyResults().stream()
                .filter(m -> m.strategyName().endsWith("-Legacy"))
                .findFirst()
                .orElse(null);
    }

    private EvalMetrics findOpt(EvalReport report) {
        return report.strategyResults().stream()
                .filter(m -> m.strategyName().endsWith("-P-OPT"))
                .findFirst()
                .orElse(null);
    }
}
