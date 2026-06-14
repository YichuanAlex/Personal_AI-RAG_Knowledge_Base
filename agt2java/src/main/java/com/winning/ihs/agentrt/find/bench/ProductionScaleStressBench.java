package com.winning.ihs.agentrt.find.bench;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 生产规模检索压测 — REST 全量（~10 万 API）+ live tushare MCP（~258 工具）。
 * <p>
 * 入口（在 agt2java 目录）：
 * <pre>
 * mvn test -Dtest=ProductionScaleStressTest#runProductionScaleStress
 * </pre>
 * 可选参数：
 * <ul>
 *   <li>{@code -Dstress.latency.runs=10000} — 每策略 latency 重复次数（默认 10000）</li>
 *   <li>{@code -Dstress.latency.warmup=10}</li>
 *   <li>{@code -Dstress.rest.maxCases=200} — REST 精度验证 case 上限</li>
 *   <li>{@code -Dstress.mcp.maxCases=150} — tushare 精度验证 case 上限</li>
 *   <li>{@code -Dtushare.mcp.url=} 或环境变量 {@code TUSHARE_MCP_URL}</li>
 * </ul>
 * 报告输出：{@code target/production-scale-stress-report.md}
 */
public final class ProductionScaleStressBench {

    public record ScaleStressResult(
            String label,
            String dataSource,
            EvalDataset dataset,
            EvalReport report) {}

    private ProductionScaleStressBench() {}

    public static List<ScaleStressResult> run() throws IOException {
        if (!ProductionCatalogBench.isDgspacePresent()) {
            throw new IllegalStateException("dgspace not found: "
                    + ProductionCatalogBench.DSPACE.toAbsolutePath());
        }

        EvalRunner runner = new EvalRunner(
                ProductionCatalogBench.SCALE_LATENCY_WARMUP,
                ProductionCatalogBench.SCALE_LATENCY_RUNS);

        List<ScaleStressResult> results = new ArrayList<>();

        EvalDataset rest = ProductionCatalogBench.buildRestFullDataset();
        results.add(new ScaleStressResult(
                "REST-FULL",
                ProductionCatalogBench.DSPACE_REST.toString(),
                rest,
                RestSearchBench.run(rest, runner)));

        String tushareUrl = ProductionCatalogBench.resolveTushareMcpUrl();
        if (tushareUrl.isBlank()) {
            throw new IllegalStateException(
                    "tushare MCP url not configured: set TUSHARE_MCP_URL or tushare.mcp.url "
                            + "or agentrt.mcp.tushare-mcp.url in application-local.properties");
        }
        EvalDataset tushare = ProductionCatalogBench.buildTushareLiveDataset();
        results.add(new ScaleStressResult(
                "MCP-TUSHARE",
                tushareUrl,
                tushare,
                McpSearchBench.run(tushare, runner)));

        return results;
    }

    public static Path defaultReportPath() {
        return Path.of("target", ProductionCatalogBench.SCALE_REPORT_FILE);
    }

    public static String toMarkdown(List<ScaleStressResult> results) {
        StringBuilder sb = new StringBuilder();
        sb.append("# Production Scale Search Stress Report\n\n");
        sb.append("**时间:** ").append(Instant.now()).append("\n\n");
        sb.append("**REST:** dgspace 全分区全量 operation（约 10 万级）\n\n");
        sb.append("**MCP:** live tushare `tools/list`（约 258 工具）\n\n");
        sb.append("**Latency 压测:** 每策略 warmup=")
                .append(ProductionCatalogBench.SCALE_LATENCY_WARMUP)
                .append(", runs=")
                .append(ProductionCatalogBench.SCALE_LATENCY_RUNS)
                .append("（轮询 case query）\n\n");

        sb.append("## 总览\n\n");
        sb.append("| 场景 | Corpus | Cases | 覆盖率 | P-OPT Hit@1 | Legacy Hit@1 | 零结果率 | p50(ms) | p95(ms) | Index(s) | SearchScore |\n");
        sb.append("|------|--------|-------|--------|-------------|--------------|----------|---------|---------|----------|-------------|\n");

        for (ScaleStressResult r : results) {
            Map<String, Object> stats = GoldenBatchExporter.summarize(r.dataset());
            EvalMetrics opt = findOpt(r.report());
            EvalMetrics legacy = findLegacy(r.report());
            sb.append(String.format("| %s | %d | %d | %.2f%% | %.3f | %.3f | %.3f | %.2f | %.2f | %.1f | **%.3f** |\n",
                    r.label(),
                    (int) stats.get("corpusSize"),
                    (int) stats.get("caseCount"),
                    ((Number) stats.get("coverage")).doubleValue() * 100,
                    opt != null ? opt.hitAt1() : 0,
                    legacy != null ? legacy.hitAt1() : 0,
                    opt != null ? opt.zeroRate() : 0,
                    opt != null ? opt.searchP50Ms() : 0,
                    opt != null ? opt.searchP95Ms() : 0,
                    opt != null ? opt.indexBuildMs() / 1000.0 : 0,
                    opt != null ? opt.findScore() : 0));
        }

        for (ScaleStressResult r : results) {
            sb.append("\n---\n\n## ").append(r.label()).append("\n\n");
            sb.append("**数据源:** `").append(r.dataSource()).append("`\n\n");
            Map<String, Object> stats = GoldenBatchExporter.summarize(r.dataset());
            sb.append("- Corpus: **").append(stats.get("corpusSize")).append("**\n");
            sb.append("- Cases: **").append(stats.get("caseCount")).append("**\n");
            sb.append("- Case 覆盖率: **")
                    .append(String.format("%.2f%%", ((Number) stats.get("coverage")).doubleValue() * 100))
                    .append("**\n\n");

            sb.append("| Strategy | Hit@1 | MRR | ZeroRate | p50 | p95 | Index(ms) | SearchScore |\n");
            sb.append("|----------|-------|-----|----------|-----|-----|-----------|-------------|\n");
            for (EvalMetrics m : r.report().strategyResults()) {
                sb.append(String.format("| %s | %.3f | %.3f | %.3f | %.2f | %.2f | %.0f | %.3f |\n",
                        m.strategyName(), m.hitAt1(), m.mrr(), m.zeroRate(),
                        m.searchP50Ms(), m.searchP95Ms(), (double) m.indexBuildMs(), m.findScore()));
            }
        }

        sb.append("\n## 说明\n\n");
        sb.append("- **Corpus** 为全量索引规模；**Cases** 为 P-OPT Hit@1 验证通过的 query 数（有意限制以控制耗时）。\n");
        sb.append("- **Latency runs** 默认 10000 次，轮询各 case query，反映生产检索延迟分布。\n");
        sb.append("- REST case 覆盖率 = cases / 全量 ops，低覆盖率不代表精度差，只表示尚未对全部 10 万 API 做 query 验证。\n");

        return sb.toString();
    }

    public static Path writeReport() throws IOException {
        List<ScaleStressResult> results = run();
        Path out = defaultReportPath();
        Files.createDirectories(out.getParent());
        Files.writeString(out, toMarkdown(results));
        return out;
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
}
