package com.winning.ihs.agentrt.find.bench;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIf;

import com.winning.ihs.agentrt.find.engine.SearchResult;
import com.winning.ihs.agentrt.rest.loader.RestFindSearch;
import com.winning.ihs.agentrt.rest.loader.RestGoldenBridge;
import com.winning.ihs.agentrt.rest.model.RestToolInfo;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * dgspace/system/rest 全量 catalog — 每条 operation 必须有 eval case（coverage=1.0）。
 * <p>
 * 建集为 O(N) 结构性分配，不做 10 万次 Hit@1 检索；另抽样验证分区内检索仍可用。
 */
@Disabled("依赖 dgSpace 环境")
class RestCompleteCoverageTest {

    private static final int SAMPLE_HIT_AT1 = 64;

    static boolean dgspacePresent() {
        return ProductionCatalogBench.isDgspacePresent()
                && ProductionCatalogBench.isRestCatalogPresent();
    }

    @Test
    @EnabledIf("dgspacePresent")
    @Timeout(value = 10, unit = TimeUnit.MINUTES)
    void restStressDatasetCoversAllOperations() throws Exception {
        long started = System.nanoTime();
        EvalDataset dataset = ProductionCatalogBench.buildRestStressDataset();
        Map<String, Object> stats = GoldenBatchExporter.summarize(dataset);
        long buildMs = (System.nanoTime() - started) / 1_000_000;

        assertThat(dataset.corpus()).isNotEmpty();
        assertThat(dataset.cases())
                .as("each REST operation should have one eval case")
                .hasSize(dataset.corpus().size());
        assertThat(stats.get("coverage"))
                .as("REST eval case coverage (structural)")
                .isEqualTo(1.0);

        assertSampledPartitionHitAt1(dataset);

        long totalMs = (System.nanoTime() - started) / 1_000_000;
        System.out.printf(
                "RestCompleteCoverageTest: corpus=%d cases=%d buildMs=%d totalMs=%d%n",
                dataset.corpus().size(), dataset.cases().size(), buildMs, totalMs);
    }

    private static void assertSampledPartitionHitAt1(EvalDataset dataset) {
        List<RestToolInfo> tools = dataset.corpus().stream()
                .map(RestGoldenBridge::toRestToolInfo)
                .toList();
        Map<String, RestFindSearch> byPartition = GoldenBatchExporter.buildPartitionSearchIndexes(tools);

        int step = Math.max(1, dataset.cases().size() / SAMPLE_HIT_AT1);
        int checked = 0;
        int hits = 0;
        for (int i = 0; i < dataset.cases().size() && checked < SAMPLE_HIT_AT1; i += step) {
            EvalCase evalCase = dataset.cases().get(i);
            String expectedKey = evalCase.relevant().get(0);
            RestToolInfo tool = tools.stream()
                    .filter(t -> expectedKey.equals(t.toolKey()))
                    .findFirst()
                    .orElse(null);
            if (tool == null) {
                continue;
            }
            RestFindSearch search = byPartition.get(tool.partitionCode());
            if (search == null) {
                continue;
            }
            List<SearchResult> ranked = search.search(evalCase.query(), 10);
            if (MetricsCalculator.hitAt1(ranked, List.of(expectedKey)) >= 1.0) {
                hits++;
            }
            checked++;
        }
        assertThat(checked).as("sample size").isGreaterThan(0);
        assertThat((double) hits / checked)
                .as("sampled partition Hit@1 on structural cases")
                .isGreaterThanOrEqualTo(0.80);
    }
}
