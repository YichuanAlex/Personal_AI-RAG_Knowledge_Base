package com.winning.ihs.agentrt.find.bench;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.nio.file.Files;
import java.nio.file.Path;

/** 生成 MCP / CLI / Skill 生产 catalog 评测报告 */
@Disabled("依赖 dgSpace 环境")
class ToolSearchIntegrationReportTest {

    private static final Path DOCS_REPORT =
            Path.of("docs/testcase/reports/tool-find-integration-report.md");

    static boolean dgspacePresent() {
        return ProductionCatalogBench.isDgspacePresent();
    }

    @Test
    @EnabledIf("dgspacePresent")
    void generateToolIntegrationReport() throws Exception {
        StringBuilder report = new StringBuilder();
        report.append("# Tool Search Integration Report\n\n");
        report.append("数据源：dgspace 生产 catalog（非 synthetic golden yaml）。\n\n");
        report.append("---\n\n");

        appendSection(report, "MCP", McpSearchBench.runAndReport(GoldenDatasetLoader.MCP_GOLDEN_CLASSPATH));
        appendSection(report, "CLI",
                new com.winning.ihs.agentrt.find.bench.ToolSearchEvalReporter("CLI")
                        .toMarkdown(CliSearchBench.run(ProductionCatalogBench.buildCliDataset())));
        appendSection(report, "Skill",
                new com.winning.ihs.agentrt.find.bench.ToolSearchEvalReporter("Skill")
                        .toMarkdown(SkillSearchBench.run(ProductionCatalogBench.buildSkillDataset())));

        report.append("## Federated (tool_search)\n\n");
        report.append("跨 REST/MCP/CLI 统一发现见 `docs/设计方案/工具发现.md`。\n");
        report.append("路由 golden 回归：`FederatedRoutingGoldenTest` + `finder/bench/federated.golden.yaml`。\n\n");
        report.append("---\n\n");

        report.append("## 汇总\n\n");
        report.append("| 场景 | 数据源 | Legacy Hit@1 | P-OPT Hit@1 |\n");
        report.append("|------|--------|-------------|-------------|\n");
        appendSummaryRow(report, "MCP", "mcp.golden.yaml（算法回归）");
        appendCliSummaryRow(report);
        appendSkillSummaryRow(report);
        report.append("\n");
        report.append("REST 接入报告见 `rest-find-integration-report.md`。\n");

        String markdown = report.toString();
        Path targetOut = Path.of("target/tool-find-integration-report.md");
        Files.createDirectories(targetOut.getParent());
        Files.writeString(targetOut, markdown);
        Files.createDirectories(DOCS_REPORT.getParent());
        Files.writeString(DOCS_REPORT, markdown);
        System.out.println(markdown);
    }

    private static void appendSection(StringBuilder report, String title, String sectionMarkdown) {
        String body = sectionMarkdown.replaceFirst("# .* Search Integration Report\\n\\n", "");
        report.append("## ").append(title).append("\n\n");
        report.append(body);
        report.append("\n---\n\n");
    }

    private static void appendSummaryRow(StringBuilder report, String label, String source) {
        var evalReport = McpSearchBench.runClasspath(GoldenDatasetLoader.MCP_GOLDEN_CLASSPATH);
        appendRow(report, label, source, evalReport);
    }

    private static void appendCliSummaryRow(StringBuilder report) throws Exception {
        appendRow(report, "CLI", "dgspace/system/tools",
                CliSearchBench.run(ProductionCatalogBench.buildCliDataset()));
    }

    private static void appendSkillSummaryRow(StringBuilder report) {
        appendRow(report, "Skill", "dgspace agents skills",
                SkillSearchBench.run(ProductionCatalogBench.buildSkillDataset()));
    }

    private static void appendRow(StringBuilder report, String label, String source,
                                  com.winning.ihs.agentrt.find.bench.EvalReport evalReport) {
        var legacy = evalReport.strategyResults().stream()
                .filter(m -> m.strategyName().endsWith("-Legacy")).findFirst().orElseThrow();
        var opt = evalReport.strategyResults().stream()
                .filter(m -> m.strategyName().endsWith("-P-OPT")).findFirst().orElseThrow();
        report.append(String.format("| %s | %s | %.2f | **%.2f** |\n",
                label, source, legacy.hitAt1(), opt.hitAt1()));
    }
}
