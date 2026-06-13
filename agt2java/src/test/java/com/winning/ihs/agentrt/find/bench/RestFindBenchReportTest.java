package com.winning.ihs.agentrt.find.bench;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

/** 生成 REST 生产接入评测报告 */
class RestFindBenchReportTest {

    private static final Path DOCS_REPORT =
            Path.of("docs/testcase/reports/rest-find-integration-report.md");

    @Test
    void generateRestIntegrationReport() throws Exception {
        String markdown = RestFindBench.runAndReport("find/bench/rest.golden.yaml");

        Path targetOut = Path.of("target/rest-find-integration-report.md");
        Files.createDirectories(targetOut.getParent());
        Files.writeString(targetOut, markdown);

        Files.createDirectories(DOCS_REPORT.getParent());
        Files.writeString(DOCS_REPORT, markdown);

        System.out.println("\n========== REST Find Integration Report ==========\n");
        System.out.println(markdown);
        System.out.println("\nSaved to:");
        System.out.println("  " + DOCS_REPORT.toAbsolutePath());
        System.out.println("  " + targetOut.toAbsolutePath());
    }
}
