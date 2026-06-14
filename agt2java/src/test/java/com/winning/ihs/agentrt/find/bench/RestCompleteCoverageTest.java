package com.winning.ihs.agentrt.find.bench;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * dgspace/system/rest 全量 catalog 检索评测 — 要求 corpus 与 case 100% 对齐。
 */
class RestCompleteCoverageTest {

    static boolean dgspacePresent() {
        return ProductionCatalogBench.isDgspacePresent()
                && ProductionCatalogBench.isRestCatalogPresent();
    }

    @Test
    @EnabledIf("dgspacePresent")
    void restStressDatasetCoversAllOperations() throws Exception {
        EvalDataset dataset = ProductionCatalogBench.buildRestStressDataset();
        Map<String, Object> stats = GoldenBatchExporter.summarize(dataset);

        assertThat(dataset.corpus()).isNotEmpty();
        assertThat(dataset.cases())
                .as("each REST operation should have one eval case")
                .hasSize(dataset.corpus().size());
        assertThat(stats.get("coverage"))
                .as("REST search eval coverage")
                .isEqualTo(1.0);
    }
}
