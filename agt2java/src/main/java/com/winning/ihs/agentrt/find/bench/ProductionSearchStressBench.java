package com.winning.ihs.agentrt.find.bench;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 生产 catalog 检索压测 — 一轮完整评估 REST / MCP / Skill / CLI。
 * <p>
 * 数据源全部来自 dgspace，query 由 P-OPT 验证通过后才纳入（非 synthetic yaml）。
 */
public final class ProductionSearchStressBench {

    private static final int LATENCY_WARMUP = 5;
    private static final int LATENCY_RUNS = 100;

    public record ScenarioStressResult(
            String label,
            String dataSource,
            EvalDataset dataset,
            EvalReport report) {}

    private ProductionSearchStressBench() {}

    public static List<ScenarioStressResult> runFullRound() throws IOException {
        if (!ProductionCatalogBench.isDgspacePresent()) {
            throw new IllegalStateException("dgspace not found at " + ProductionCatalogBench.DSPACE.toAbsolutePath());
        }

        EvalRunner runner = new EvalRunner(LATENCY_WARMUP, LATENCY_RUNS);
        List<ScenarioStressResult> results = new ArrayList<>();

        EvalDataset rest = ProductionCatalogBench.buildRestStressDataset();
        results.add(new ScenarioStressResult("REST", restSource(), rest,
                RestSearchBench.run(rest, runner)));

        EvalDataset mcp = ProductionCatalogBench.buildMcpStressDataset();
        results.add(new ScenarioStressResult("MCP", mcpSource(), mcp,
                McpSearchBench.run(mcp, runner)));

        EvalDataset skill = ProductionCatalogBench.buildSkillStressDataset();
        results.add(new ScenarioStressResult("Skill", skillSource(), skill,
                SkillSearchBench.run(skill, runner)));

        EvalDataset cli = ProductionCatalogBench.buildCliStressDataset();
        results.add(new ScenarioStressResult("CLI", cliSource(), cli,
                CliSearchBench.run(cli, runner)));

        return results;
    }

    public static String toMarkdown(List<ScenarioStressResult> results) {
        StringBuilder sb = new StringBuilder();
        sb.append("# Production Search Stress Test Report\n\n");
        sb.append("**数据源:** dgspace 真实 catalog（REST catalog.json / Skill SKILL.md / CLI tool.yaml / MCP 工具清单.md）\n\n");
        sb.append("**压测:** 每场景 Legacy vs P-OPT，latency 重复 ").append(LATENCY_RUNS).append(" 次\n\n");

        sb.append("## 总览\n\n");
        sb.append("| 场景 | 数据源 | Corpus | Cases | 覆盖率 | P-OPT Hit@1 | P-OPT MRR | 零结果率 | p95(ms) | SearchScore | 结论 |\n");
        sb.append("|------|--------|--------|-------|--------|-------------|-----------|----------|---------|-------------|------|\n");

        for (ScenarioStressResult r : results) {
            Map<String, Object> summary = GoldenBatchExporter.summarize(r.dataset());
            EvalMetrics opt = findOpt(r.report());
            EvalMetrics legacy = findLegacy(r.report());
            String verdict = verdict(opt, legacy);
            sb.append(String.format("| %s | %s | %d | %d | %.0f%% | %.2f | %.2f | %.2f | %.1f | **%.3f** | %s |\n",
                    r.label(),
                    r.dataSource(),
                    (int) summary.get("corpusSize"),
                    (int) summary.get("caseCount"),
                    ((Number) summary.get("coverage")).doubleValue() * 100,
                    opt != null ? opt.hitAt1() : 0,
                    opt != null ? opt.mrr() : 0,
                    opt != null ? opt.zeroRate() : 0,
                    opt != null ? opt.searchP95Ms() : 0,
                    opt != null ? opt.findScore() : 0,
                    verdict));
        }

        for (ScenarioStressResult r : results) {
            sb.append("\n---\n\n");
            sb.append("## ").append(r.label()).append("\n\n");
            sb.append("**数据源:** `").append(r.dataSource()).append("`\n\n");
            Map<String, Object> stats = GoldenBatchExporter.summarize(r.dataset());
            sb.append("- Corpus: ").append(stats.get("corpusSize"))
                    .append(", Cases: ").append(stats.get("caseCount"))
                    .append(", 覆盖率: ")
                    .append(String.format("%.0f%%", ((Number) stats.get("coverage")).doubleValue() * 100))
                    .append(", 中文 case: ").append(stats.get("chineseCases")).append("\n\n");
            appendScenarioDetail(sb, r);
        }

        sb.append("\n## 改进建议（汇总）\n\n");
        appendGlobalRecommendations(sb, results);

        return sb.toString();
    }

    public static void writeReport(Path outFile) throws IOException {
        List<ScenarioStressResult> results = runFullRound();
        String md = toMarkdown(results);
        Files.createDirectories(outFile.getParent());
        Files.writeString(outFile, md);
    }

    private static void appendScenarioDetail(StringBuilder sb, ScenarioStressResult r) {
        sb.append("| Strategy | Hit@1 | MRR | NDCG@K | ZeroRate | SearchScore | p50(ms) | p95(ms) | Index(ms) |\n");
        sb.append("|----------|-------|-----|--------|----------|-------------|---------|---------|----------|\n");
        for (EvalMetrics m : r.report().strategyResults()) {
            sb.append(String.format("| %s | %.2f | %.2f | %.2f | %.2f | %.3f | %.1f | %.1f | %.1f |\n",
                    m.strategyName(), m.hitAt1(), m.mrr(), m.ndcgAtK(), m.zeroRate(),
                    m.findScore(), m.searchP50Ms(), m.searchP95Ms(), m.indexBuildMs()));
        }
        EvalMetrics opt = findOpt(r.report());
        if (opt != null && opt.bucketMetrics().containsKey("chinese_mixed")) {
            var cn = opt.bucketMetrics().get("chinese_mixed");
            sb.append(String.format("\n- `chinese_mixed` 分桶: Hit@1=%.2f, MRR=%.2f (%d cases)\n",
                    cn.hitAt1(), cn.mrr(), cn.count()));
        }
    }

    private static void appendGlobalRecommendations(StringBuilder sb, List<ScenarioStressResult> results) {
        List<String> items = new ArrayList<>();
        for (ScenarioStressResult r : results) {
            EvalMetrics opt = findOpt(r.report());
            if (opt == null) {
                items.add("- **" + r.label() + "**: 无 P-OPT 结果，检查 corpus/cases 是否为空。");
                continue;
            }
            if (r.dataset().cases().isEmpty()) {
                items.add("- **" + r.label() + "**: corpus 有 " + r.dataset().corpus().size()
                        + " 条但无验证 case，需补 query 生成规则或同义词。");
            } else if (opt.hitAt1() < 0.85 || opt.zeroRate() > 0.15) {
                items.add("- **" + r.label() + "**: Hit@1=" + fmt(opt.hitAt1())
                        + " / 零结果=" + fmt(opt.zeroRate()) + "，建议补 `tool-search.yaml` 同义词或场景 L4Scorer 字段权重。");
            } else if (opt.searchP95Ms() > 20) {
                items.add("- **" + r.label() + "**: p95=" + fmt(opt.searchP95Ms()) + "ms，corpus="
                        + r.dataset().corpus().size() + "，关注索引构建与全量扫描。");
            } else {
                items.add("- **" + r.label() + "**: 当前达标（Hit@1=" + fmt(opt.hitAt1())
                        + ", p95=" + fmt(opt.searchP95Ms()) + "ms），优先扩大 case 覆盖而非改管道。");
            }
        }
        items.forEach(line -> sb.append(line).append('\n'));
    }

    private static String verdict(EvalMetrics opt, EvalMetrics legacy) {
        if (opt == null) {
            return "无数据";
        }
        if (opt.caseCount() == 0) {
            return "无 case";
        }
        if (opt.hitAt1() >= 0.90 && opt.zeroRate() <= 0.10) {
            if (legacy != null && opt.findScore() >= legacy.findScore()) {
                return "达标";
            }
            return "精度达标";
        }
        if (opt.hitAt1() >= 0.75) {
            return "待优化";
        }
        return "需改进";
    }

    private static EvalMetrics findOpt(EvalReport report) {
        return report.strategyResults().stream()
                .filter(m -> m.strategyName().endsWith("-P-OPT"))
                .findFirst().orElse(null);
    }

    private static EvalMetrics findLegacy(EvalReport report) {
        return report.strategyResults().stream()
                .filter(m -> m.strategyName().endsWith("-Legacy"))
                .findFirst().orElse(null);
    }

    private static String fmt(double v) {
        return String.format("%.2f", v);
    }

    private static String restSource() {
        return ProductionCatalogBench.DSPACE_REST.toString();
    }

    private static String mcpSource() {
        return ProductionCatalogBench.mcpToolListPath().toString();
    }

    private static String skillSource() {
        return ProductionCatalogBench.DSPACE.resolve("agents").toString();
    }

    private static String cliSource() {
        return ProductionCatalogBench.DSPACE_TOOLS.toString();
    }
}
