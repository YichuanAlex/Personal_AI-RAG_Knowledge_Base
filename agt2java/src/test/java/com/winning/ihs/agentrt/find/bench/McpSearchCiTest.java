package com.winning.ihs.agentrt.find.bench;

import com.winning.ihs.agentrt.find.bench.EvalMetrics;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import static org.assertj.core.api.Assertions.assertThat;

/** MCP 生产 P-OPT CI 门禁 */
@Disabled("依赖 dgSpace 环境")
class McpSearchCiTest {

    private static final double MIN_HIT_AT1 = 0.75;
    private static final double MIN_MRR = 0.75;
    private static final double MAX_ZERO_RATE = 0.20;

    @Test
    void mcpProductionPipelineMeetsQualityGates() {
        EvalMetrics metrics = McpSearchBench.runProductionOptimal(GoldenDatasetLoader.MCP_GOLDEN_CLASSPATH);

        assertThat(metrics.strategyName()).isEqualTo("MCP-P-OPT");
        assertThat(metrics.hitAt1()).isGreaterThanOrEqualTo(MIN_HIT_AT1);
        assertThat(metrics.mrr()).isGreaterThanOrEqualTo(MIN_MRR);
        assertThat(metrics.zeroRate()).isLessThanOrEqualTo(MAX_ZERO_RATE);
    }

    @Test
    void mcpOptBeatsLegacyOnGoldenSet() {
        var report = McpSearchBench.runClasspath(GoldenDatasetLoader.MCP_GOLDEN_CLASSPATH);
        EvalMetrics legacy = report.strategyResults().stream()
                .filter(m -> "MCP-Legacy".equals(m.strategyName()))
                .findFirst().orElseThrow();
        EvalMetrics opt = report.strategyResults().stream()
                .filter(m -> "MCP-P-OPT".equals(m.strategyName()))
                .findFirst().orElseThrow();

        assertThat(opt.findScore()).isGreaterThanOrEqualTo(legacy.findScore());
        assertThat(opt.hitAt1()).isGreaterThanOrEqualTo(legacy.hitAt1());
    }
}
