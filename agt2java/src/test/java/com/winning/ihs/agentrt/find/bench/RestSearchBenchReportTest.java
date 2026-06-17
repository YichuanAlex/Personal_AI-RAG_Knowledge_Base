package com.winning.ihs.agentrt.find.bench;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.nio.file.Files;
import java.nio.file.Path;

/** 生成 REST 生产 catalog 评测报告 */
@Disabled("依赖 dgSpace 环境")
class RestSearchBenchReportTest {

    static boolean dgspacePresent() {
        return ProductionCatalogBench.isRestCatalogPresent();
    }

    @Test
    @EnabledIf("dgspacePresent")
    void generateRestIntegrationReport() throws Exception {
        var dataset = ProductionCatalogBench.buildRestDataset();
        String markdown = new com.winning.ihs.agentrt.find.bench.RestSearchEvalReporter()
                .toMarkdown(RestSearchBench.run(dataset));

        Path docsOut = Path.of("docs/testcase/reports/rest-find-integration-report.md");
        Path targetOut = Path.of("target/rest-find-integration-report.md");
        Files.createDirectories(docsOut.getParent());
        Files.writeString(docsOut, markdown);
        Files.writeString(targetOut, markdown);
        System.out.println(markdown);
    }
}
