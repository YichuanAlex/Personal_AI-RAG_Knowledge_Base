package com.winning.ihs.agentrt.find.bench;

import com.winning.ihs.agentrt.find.bench.model.EvalMetrics;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Skill 生产 P-OPT CI 门禁 */
class SkillFindCiTest {

    private static final double MIN_HIT_AT1 = 0.75;
    private static final double MIN_MRR = 0.75;
    private static final double MAX_ZERO_RATE = 0.20;

    @Test
    void skillProductionPipelineMeetsQualityGates() {
        EvalMetrics metrics = SkillFindBench.runProductionOptimal("find/bench/skill.golden.yaml");

        assertThat(metrics.strategyName()).isEqualTo("Skill-P-OPT");
        assertThat(metrics.hitAt1()).isGreaterThanOrEqualTo(MIN_HIT_AT1);
        assertThat(metrics.mrr()).isGreaterThanOrEqualTo(MIN_MRR);
        assertThat(metrics.zeroRate()).isLessThanOrEqualTo(MAX_ZERO_RATE);
    }

    @Test
    void skillOptBeatsLegacyOnGoldenSet() {
        var report = SkillFindBench.runClasspath("find/bench/skill.golden.yaml");
        EvalMetrics legacy = report.strategyResults().stream()
                .filter(m -> "Skill-Legacy".equals(m.strategyName()))
                .findFirst().orElseThrow();
        EvalMetrics opt = report.strategyResults().stream()
                .filter(m -> "Skill-P-OPT".equals(m.strategyName()))
                .findFirst().orElseThrow();

        assertThat(opt.findScore()).isGreaterThanOrEqualTo(legacy.findScore());
        assertThat(opt.hitAt1()).isGreaterThanOrEqualTo(legacy.hitAt1());
    }
}
