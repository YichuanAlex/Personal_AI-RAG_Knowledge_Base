package com.winning.ihs.agentrt.find.bench;

import com.winning.ihs.agentrt.find.bench.GoldenDatasetLoader;
import com.winning.ihs.agentrt.find.bench.EvalDataset;
import com.winning.ihs.agentrt.find.bench.EvalMetrics;
import com.winning.ihs.agentrt.find.bench.EvalReport;
import com.winning.ihs.agentrt.find.bench.PipelineEvalReporter;
import com.winning.ihs.agentrt.find.bench.EvalRunner;
import com.winning.ihs.agentrt.find.bench.SearchPipelineMatrix;
import com.winning.ihs.agentrt.find.bench.SearchStrategies;
import com.winning.ihs.agentrt.find.bench.SearchStrategy;
import com.winning.ihs.agentrt.find.engine.SearchEngine;

import java.util.List;

/**
 * Search 管道 Benchmark — 跑 P0～P9 + P-OPT 矩阵，输出最优管道报告。
 */
public final class SearchPipelineBench {

    private SearchPipelineBench() {}

    public static EvalReport runClasspath(String resourcePath) {
        GoldenDatasetLoader loader = new GoldenDatasetLoader();
        EvalDataset dataset = loader.loadFromClasspath(resourcePath);
        return run(dataset);
    }

    public static EvalReport run(EvalDataset dataset) {
        SearchStrategies.Preset preset = mapPreset(dataset.scenario());
        List<SearchStrategy> strategies = SearchPipelineMatrix.fullMatrix(preset, dataset.corpus());
        EvalRunner runner = new EvalRunner();
        return runner.compare(strategies, dataset);
    }

    /** 仅评估生产最优管道 P-OPT */
    public static EvalMetrics runOptimal(String resourcePath) {
        GoldenDatasetLoader loader = new GoldenDatasetLoader();
        EvalDataset dataset = loader.loadFromClasspath(resourcePath);
        SearchStrategies.Preset preset = mapPreset(dataset.scenario());
        SearchStrategy optimal = SearchPipelineMatrix.optimalStrategy(preset, dataset.corpus());
        return new EvalRunner().evaluate(optimal, dataset);
    }

    public static String runAndReport(String resourcePath) {
        EvalReport report = runClasspath(resourcePath);
        return new PipelineEvalReporter().toMarkdown(report);
    }

    /** 生产默认 SearchEngine（P-OPT 配置） */
    public static SearchEngine optimalEngine(String scenario) {
        return SearchPipelineMatrix.optimalEngine(mapPreset(scenario));
    }

    private static SearchStrategies.Preset mapPreset(String scenario) {
        if (scenario == null) return SearchStrategies.Preset.MCP;
        return switch (scenario.toLowerCase()) {
            case "cli" -> SearchStrategies.Preset.CLI;
            case "rest" -> SearchStrategies.Preset.REST;
            case "skill" -> SearchStrategies.Preset.SKILL;
            default -> SearchStrategies.Preset.MCP;
        };
    }
}
