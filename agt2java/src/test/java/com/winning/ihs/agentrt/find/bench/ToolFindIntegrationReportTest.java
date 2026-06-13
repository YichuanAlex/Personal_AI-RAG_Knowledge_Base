package com.winning.ihs.agentrt.find.bench;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

/** 生成 MCP / CLI / Skill 生产接入评测报告 */
class ToolFindIntegrationReportTest {

    private static final Path DOCS_REPORT =
            Path.of("docs/testcase/reports/tool-find-integration-report.md");

    @Test
    void generateToolIntegrationReport() throws Exception {
        StringBuilder report = new StringBuilder();
        report.append("# Tool Find Integration Report\n\n");
        report.append("MCP / CLI / Skill 生产检索接入 find P-OPT 的 Legacy vs P-OPT 对比。\n\n");
        report.append("---\n\n");

        appendSection(report, "MCP", McpFindBench.runAndReport("find/bench/mcp.golden.yaml"));
        appendSection(report, "CLI", CliFindBench.runAndReport("find/bench/cli.golden.yaml"));
        appendSection(report, "Skill", SkillFindBench.runAndReport("find/bench/skill.golden.yaml"));

        report.append("## 汇总\n\n");
        report.append("| 场景 | Legacy Hit@1 | P-OPT Hit@1 | Legacy FindScore | P-OPT FindScore |\n");
        report.append("|------|-------------|-------------|------------------|----------------|\n");
        appendSummaryRow(report, "MCP", "find/bench/mcp.golden.yaml");
        appendSummaryRow(report, "CLI", "find/bench/cli.golden.yaml");
        appendSummaryRow(report, "Skill", "find/bench/skill.golden.yaml");
        report.append("\n");
        report.append("REST 接入报告见 `rest-find-integration-report.md`。\n");

        String markdown = report.toString();
        Path targetOut = Path.of("target/tool-find-integration-report.md");
        Files.createDirectories(targetOut.getParent());
        Files.writeString(targetOut, markdown);

        Files.createDirectories(DOCS_REPORT.getParent());
        Files.writeString(DOCS_REPORT, markdown);

        System.out.println("\n========== Tool Find Integration Report ==========\n");
        System.out.println(markdown);
        System.out.println("\nSaved to:");
        System.out.println("  " + DOCS_REPORT.toAbsolutePath());
        System.out.println("  " + targetOut.toAbsolutePath());
    }

    private static void appendSection(StringBuilder report, String title, String sectionMarkdown) {
        report.append("<!-- ").append(title).append(" -->\n\n");
        String body = sectionMarkdown.replaceFirst("# .* Find Integration Report\\n\\n", "");
        report.append("## ").append(title).append("\n\n");
        report.append(body);
        report.append("\n---\n\n");
    }

    private static void appendSummaryRow(StringBuilder report, String label, String goldenPath) {
        var evalReport = switch (label) {
            case "MCP" -> McpFindBench.runClasspath(goldenPath);
            case "CLI" -> CliFindBench.runClasspath(goldenPath);
            case "Skill" -> SkillFindBench.runClasspath(goldenPath);
            default -> throw new IllegalArgumentException(label);
        };
        var legacy = evalReport.strategyResults().stream()
                .filter(m -> m.strategyName().endsWith("-Legacy")).findFirst().orElseThrow();
        var opt = evalReport.strategyResults().stream()
                .filter(m -> m.strategyName().endsWith("-P-OPT")).findFirst().orElseThrow();
        report.append(String.format("| %s | %.2f | **%.2f** | %.3f | **%.3f** |\n",
                label, legacy.hitAt1(), opt.hitAt1(), legacy.findScore(), opt.findScore()));
    }
}
