package com.winning.ihs.agentrt.find.bench;

import com.winning.ihs.agentrt.find.bench.loader.GoldenDatasetLoader;
import com.winning.ihs.agentrt.find.bench.model.EvalCase;
import com.winning.ihs.agentrt.find.bench.model.EvalDataset;
import com.winning.ihs.agentrt.find.bench.model.EvalMetrics;
import com.winning.ihs.agentrt.find.bench.model.EvalReport;
import com.winning.ihs.agentrt.find.bench.report.EvalReporter;
import com.winning.ihs.agentrt.find.bench.runner.EvalRunner;
import com.winning.ihs.agentrt.find.bench.runner.FindStrategies;
import com.winning.ihs.agentrt.find.bench.runner.MetricsCalculator;
import com.winning.ihs.agentrt.find.model.SearchDocument;
import com.winning.ihs.agentrt.find.model.SearchResult;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class FindBenchTest {

    @Test
    void goldenDatasetLoaderParsesYaml() {
        EvalDataset dataset = new GoldenDatasetLoader()
                .loadFromClasspath("find/bench/mcp.golden.yaml");

        assertThat(dataset.scenario()).isEqualTo("mcp");
        assertThat(dataset.corpus()).hasSizeGreaterThanOrEqualTo(8);
        assertThat(dataset.cases()).hasSizeGreaterThanOrEqualTo(8);
        assertThat(dataset.cases().get(0).query()).isNotBlank();
    }

    @Test
    void metricsCalculatorHitAt1AndMrr() {
        SearchDocument doc1 = SearchDocument.of("a", "text");
        SearchDocument doc2 = SearchDocument.of("b", "text");
        List<SearchResult> ranked = List.of(
                new SearchResult(doc2, 0.9),
                new SearchResult(doc1, 0.5)
        );

        assertThat(MetricsCalculator.hitAt1(ranked, List.of("a"))).isEqualTo(0.0);
        assertThat(MetricsCalculator.mrr(ranked, List.of("a"))).isEqualTo(0.5);
        assertThat(MetricsCalculator.hitAt1(ranked, List.of("b"))).isEqualTo(1.0);
    }

    @Test
    void metricsCalculatorNdcg() {
        SearchDocument d1 = SearchDocument.of("r1", "t");
        SearchDocument d2 = SearchDocument.of("p1", "t");
        SearchDocument d3 = SearchDocument.of("x", "t");
        List<SearchResult> ranked = List.of(
                new SearchResult(d1, 1.0),
                new SearchResult(d3, 0.5),
                new SearchResult(d2, 0.3)
        );
        Map<String, Double> grades = Map.of("r1", 1.0, "p1", 0.5);
        double ndcg = MetricsCalculator.ndcgAtK(ranked, grades, 3);
        assertThat(ndcg).isGreaterThan(0.7);
    }

    @Test
    void runMcpBenchmarkProducesReport() {
        EvalReport report = FindBench.runClasspath("find/bench/mcp.golden.yaml");

        assertThat(report.strategyResults()).hasSize(5);
        assertThat(report.best()).isNotNull();

        String markdown = new EvalReporter().toMarkdown(report);
        assertThat(markdown).contains("Find Benchmark Report");
        assertThat(markdown).contains("Hit@1");
        assertThat(markdown).contains("FindScore");

        // 精确匹配场景：至少一个策略 Hit@1 应较高
        EvalMetrics best = report.best();
        assertThat(best.hitAt1()).isGreaterThan(0.5);
        assertThat(best.mrr()).isGreaterThan(0.5);
    }

    @Test
    void hybridShouldBeatOrMatchFieldOnExactQueries() {
        EvalDataset dataset = new GoldenDatasetLoader()
                .loadFromClasspath("find/bench/mcp.golden.yaml");
        EvalRunner runner = new EvalRunner();

        EvalMetrics a1 = runner.evaluate(
                FindStrategies.fieldFullScan(FindStrategies.Preset.MCP, dataset.corpus()), dataset);
        EvalMetrics a4 = runner.evaluate(
                FindStrategies.hybridRrf(FindStrategies.Preset.MCP, dataset.corpus()), dataset);

        // Hybrid 综合分不应显著低于纯字段匹配
        assertThat(a4.findScore()).isGreaterThanOrEqualTo(a1.findScore() - 0.05);
    }

    @Test
    void evalCaseRelevanceGrades() {
        EvalCase c = new EvalCase("t1", "q",
                List.of("a"), List.of("b"), List.of(), List.of());
        assertThat(c.relevanceGrades()).containsEntry("a", 1.0);
        assertThat(c.relevanceGrades()).containsEntry("b", 0.5);
    }
}
