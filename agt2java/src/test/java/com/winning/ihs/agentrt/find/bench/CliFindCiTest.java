package com.winning.ihs.agentrt.find.bench;

import com.winning.ihs.agentrt.find.bench.model.EvalMetrics;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** CLI 生产 P-OPT CI 门禁 */
class CliFindCiTest {

    private static final double MIN_HIT_AT1 = 0.90;
    private static final double MIN_MRR = 0.75;
    private static final double MAX_ZERO_RATE = 0.20;

    @Test
    void cliProductionPipelineMeetsQualityGates() {
        EvalMetrics metrics = CliFindBench.runProductionOptimal("find/bench/cli.golden.yaml");

        assertThat(metrics.strategyName()).isEqualTo("CLI-P-OPT");
        assertThat(metrics.hitAt1()).isGreaterThanOrEqualTo(MIN_HIT_AT1);
        assertThat(metrics.mrr()).isGreaterThanOrEqualTo(MIN_MRR);
        assertThat(metrics.zeroRate()).isLessThanOrEqualTo(MAX_ZERO_RATE);
    }

    @Test
    void cliOptBeatsLegacyOnGoldenSet() {
        var report = CliFindBench.runClasspath("find/bench/cli.golden.yaml");
        EvalMetrics legacy = report.strategyResults().stream()
                .filter(m -> "CLI-Legacy".equals(m.strategyName()))
                .findFirst().orElseThrow();
        EvalMetrics opt = report.strategyResults().stream()
                .filter(m -> "CLI-P-OPT".equals(m.strategyName()))
                .findFirst().orElseThrow();

        assertThat(opt.findScore()).isGreaterThanOrEqualTo(legacy.findScore());
        assertThat(opt.hitAt1()).isGreaterThanOrEqualTo(legacy.hitAt1());
    }
}
