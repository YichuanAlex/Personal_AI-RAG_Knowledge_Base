package com.winning.ihs.agentrt.find.bench;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.Timeout;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 生产规模压测入口 — REST 全量 ~10 万 + tushare live ~258 工具，默认 10000 次 latency。
 *
 * <pre>
 * cd agentrt/agt2java
 * mvn test -Dtest=ProductionScaleStressTest#runProductionScaleStress
 * </pre>
 *
 * 报告：target/production-scale-stress-report.md
 */
@Disabled("依赖 dgSpace 环境")
class ProductionScaleStressTest {

    static boolean prerequisitesPresent() {
        return ProductionCatalogBench.isDgspacePresent()
                && !ProductionCatalogBench.resolveTushareMcpUrl().isBlank();
    }

    @Test
    @EnabledIf("prerequisitesPresent")
    @Timeout(value = 2, unit = TimeUnit.HOURS)
    void runProductionScaleStress() throws Exception {
        List<ProductionScaleStressBench.ScaleStressResult> results =
                ProductionScaleStressBench.run();

        assertThat(results).hasSize(2);

        Path report = ProductionScaleStressBench.defaultReportPath();
        Files.writeString(report, ProductionScaleStressBench.toMarkdown(results));

        System.out.println(Files.readString(report));
        System.out.println("\n=== 报告已写入: " + report.toAbsolutePath() + " ===");
        System.out.println("Latency runs: " + ProductionCatalogBench.SCALE_LATENCY_RUNS);
        System.out.println("REST corpus: " + results.get(0).dataset().corpus().size());
        System.out.println("Tushare corpus: " + results.get(1).dataset().corpus().size());

        for (ProductionScaleStressBench.ScaleStressResult r : results) {
            assertThat(r.dataset().corpus()).as("%s corpus", r.label()).isNotEmpty();
            assertThat(r.report().strategyResults()).hasSizeGreaterThanOrEqualTo(2);
        }
    }
}
