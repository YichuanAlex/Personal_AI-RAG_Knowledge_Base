package com.winning.ihs.agentrt.find.bench;

import com.winning.ihs.agentrt.find.bench.EvalMetrics;
import com.winning.ihs.agentrt.find.bench.SearchPipelineMatrix;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * CI 门禁 — 检索算法达标后才允许消费端替换（绑定 P-OPT 固定管道）。
 */
@Disabled("依赖 dgSpace 环境")
class SearchBenchCiTest {

    private static final double MIN_HIT_AT1 = 0.75;
    private static final double MIN_MRR = 0.75;
    private static final double MAX_ZERO_RATE = 0.20;
    private static final double MIN_CHINESE_HIT1 = 0.75;
    private static final double MIN_SYNONYM_RECALL = 0.50;

    @Test
    void mcpBenchmarkMeetsQualityGates() {
        EvalMetrics metrics = SearchPipelineBench.runOptimal(GoldenDatasetLoader.MCP_GOLDEN_CLASSPATH);
        assertThat(metrics.strategyName()).isEqualTo(SearchPipelineMatrix.OPTIMAL_ID);

        assertThat(metrics.hitAt1())
                .as("Hit@1 应 >= %.2f", MIN_HIT_AT1)
                .isGreaterThanOrEqualTo(MIN_HIT_AT1);

        assertThat(metrics.mrr())
                .as("MRR 应 >= %.2f", MIN_MRR)
                .isGreaterThanOrEqualTo(MIN_MRR);

        assertThat(metrics.zeroRate())
                .as("零结果率应 <= %.2f", MAX_ZERO_RATE)
                .isLessThanOrEqualTo(MAX_ZERO_RATE);

        EvalMetrics.BucketMetrics chinese = metrics.bucketMetrics().get("chinese_mixed");
        if (chinese != null) {
            assertThat(chinese.hitAt1())
                    .as("chinese_mixed 分桶 Hit@1")
                    .isGreaterThanOrEqualTo(MIN_CHINESE_HIT1);
        }

        EvalMetrics.BucketMetrics synonym = metrics.bucketMetrics().get("synonym");
        if (synonym != null) {
            assertThat(synonym.recallAtK())
                    .as("synonym 分桶 Recall@K")
                    .isGreaterThanOrEqualTo(MIN_SYNONYM_RECALL);
        }
    }
}
