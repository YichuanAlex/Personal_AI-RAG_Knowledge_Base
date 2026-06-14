package com.winning.ihs.agentrt.find.bench;

import com.winning.ihs.agentrt.find.bench.EvalDataset;
import com.winning.ihs.agentrt.find.bench.EvalMetrics;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 生产 catalog CI — 直接从 dgspace 加载 REST / Skill / CLI，验证 P-OPT。
 * <p>
 * 与 synthetic golden yaml 不同，本测试的数据源与生产运行时一致。
 */
class ProductionCatalogSearchCiTest {

    private static final double MIN_HIT_AT1 = 0.90;
    private static final double MIN_MRR = 0.85;
    private static final double MAX_ZERO_RATE = 0.10;
    private static final int MIN_CASES = 5;

    static boolean dgspacePresent() {
        return ProductionCatalogBench.isDgspacePresent();
    }

    @Test
    @EnabledIf("dgspacePresent")
    void restProductionCatalogMeetsQualityGates() throws Exception {
        EvalDataset dataset = ProductionCatalogBench.buildRestDataset();
        assertProductionDataset(dataset, "REST");

        EvalMetrics metrics = RestSearchBench.runProductionOptimal(dataset);
        assertQualityGates(metrics, "REST-P-OPT");
    }

    @Test
    @EnabledIf("dgspacePresent")
    void skillProductionCatalogMeetsQualityGates() {
        EvalDataset dataset = ProductionCatalogBench.buildSkillDataset();
        assertProductionDataset(dataset, "Skill");

        EvalMetrics metrics = SkillSearchBench.runProductionOptimal(dataset);
        assertQualityGates(metrics, "Skill-P-OPT");
    }

    @Test
    @EnabledIf("dgspacePresent")
    void cliProductionCatalogMeetsQualityGates() throws Exception {
        EvalDataset dataset = ProductionCatalogBench.buildCliDataset();
        assertProductionDataset(dataset, "CLI");

        EvalMetrics metrics = CliSearchBench.runProductionOptimal(dataset);
        assertQualityGates(metrics, "CLI-P-OPT");
    }

    @Test
    @EnabledIf("dgspacePresent")
    void restOptBeatsLegacyOnProductionCatalog() throws Exception {
        EvalDataset dataset = ProductionCatalogBench.buildRestDataset();
        assertThat(dataset.cases()).isNotEmpty();

        var report = RestSearchBench.run(dataset);
        EvalMetrics legacy = report.strategyResults().stream()
                .filter(m -> "REST-Legacy".equals(m.strategyName()))
                .findFirst().orElseThrow();
        EvalMetrics opt = report.strategyResults().stream()
                .filter(m -> "REST-P-OPT".equals(m.strategyName()))
                .findFirst().orElseThrow();

        assertThat(opt.findScore()).isGreaterThanOrEqualTo(legacy.findScore());
        assertThat(opt.hitAt1()).isGreaterThanOrEqualTo(legacy.hitAt1());
    }

    private static void assertProductionDataset(EvalDataset dataset, String label) {
        assertThat(dataset.corpus())
                .as("%s corpus from dgspace", label)
                .isNotEmpty();
        assertThat(dataset.cases())
                .as("%s cases auto-generated from production catalog", label)
                .hasSizeGreaterThanOrEqualTo(MIN_CASES);
    }

    private static void assertQualityGates(EvalMetrics metrics, String expectedStrategy) {
        assertThat(metrics.strategyName()).isEqualTo(expectedStrategy);
        assertThat(metrics.hitAt1()).isGreaterThanOrEqualTo(MIN_HIT_AT1);
        assertThat(metrics.mrr()).isGreaterThanOrEqualTo(MIN_MRR);
        assertThat(metrics.zeroRate()).isLessThanOrEqualTo(MAX_ZERO_RATE);
    }
}
