package com.winning.ihs.agentrt.find.bench;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 生成并输出 Benchmark 报告 — 运行后可查看 target/find-bench-report.md
 */
@Disabled("依赖 dgSpace 环境")
class SearchBenchReportTest {

    @Test
    void generateReport() throws Exception {
        String markdown = SearchBench.runAndReport(GoldenDatasetLoader.MCP_GOLDEN_CLASSPATH);
        Path out = Path.of("target/find-bench-report.md");
        Files.createDirectories(out.getParent());
        Files.writeString(out, markdown);
        System.out.println("\n========== Search Benchmark Report ==========\n");
        System.out.println(markdown);
        System.out.println("\n========== Report saved to: " + out.toAbsolutePath() + " ==========\n");
    }
}
