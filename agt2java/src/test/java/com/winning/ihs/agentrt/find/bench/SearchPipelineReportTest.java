package com.winning.ihs.agentrt.find.bench;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 生成 Search 管道评测报告 — 运行后查看 docs/testcase/reports/find-pipeline-report.md
 */
@Disabled("依赖 dgSpace 环境")
class SearchPipelineReportTest {

    private static final Path DOCS_REPORT =
            Path.of("docs/testcase/reports/find-pipeline-report.md");

    @Test
    void generatePipelineReport() throws Exception {
        String markdown = SearchPipelineBench.runAndReport(GoldenDatasetLoader.MCP_GOLDEN_CLASSPATH);

        Path targetOut = Path.of("target/find-pipeline-report.md");
        Files.createDirectories(targetOut.getParent());
        Files.writeString(targetOut, markdown);

        Files.createDirectories(DOCS_REPORT.getParent());
        Files.writeString(DOCS_REPORT, markdown);

        System.out.println("\n========== Search Pipeline Report ==========\n");
        System.out.println(markdown);
        System.out.println("\n========== Saved to: ==========");
        System.out.println("  " + DOCS_REPORT.toAbsolutePath());
        System.out.println("  " + targetOut.toAbsolutePath());
        System.out.println();
    }
}
