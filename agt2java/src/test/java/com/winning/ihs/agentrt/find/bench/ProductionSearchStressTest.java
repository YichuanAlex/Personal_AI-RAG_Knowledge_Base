package com.winning.ihs.agentrt.find.bench;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 生产 catalog 检索压测 — 一轮完整评估（REST / MCP / Skill / CLI），输出真实数据报告。
 */
@Disabled("依赖 dgSpace 环境")
class ProductionSearchStressTest {

    static boolean dgspacePresent() {
        return ProductionCatalogBench.isDgspacePresent();
    }

    @Test
    @EnabledIf("dgspacePresent")
    void runProductionSearchStressRound() throws Exception {
        List<ProductionSearchStressBench.ScenarioStressResult> results =
                ProductionSearchStressBench.runFullRound();

        assertThat(results).hasSize(4);

        String markdown = ProductionSearchStressBench.toMarkdown(results);
        Path out = Path.of("target", "production-search-stress-report.md");
        Files.createDirectories(out.getParent());
        Files.writeString(out, markdown);

        System.out.println(markdown);
        System.out.println("\nSaved: " + out.toAbsolutePath());

        for (ProductionSearchStressBench.ScenarioStressResult r : results) {
            assertThat(r.dataset().corpus())
                    .as("%s corpus from dgspace", r.label())
                    .isNotEmpty();
            assertThat(r.report().strategyResults())
                    .as("%s strategies", r.label())
                    .hasSizeGreaterThanOrEqualTo(2);
        }
    }
}
