package com.winning.ihs.agentrt.find.bench;

import com.winning.ihs.agentrt.find.bench.loader.GoldenDatasetLoader;
import com.winning.ihs.agentrt.find.bench.model.EvalDataset;
import com.winning.ihs.agentrt.find.bench.model.EvalMetrics;
import com.winning.ihs.agentrt.find.bench.model.EvalReport;
import com.winning.ihs.agentrt.find.bench.report.PipelineEvalReporter;
import com.winning.ihs.agentrt.find.bench.runner.EvalRunner;
import com.winning.ihs.agentrt.find.bench.runner.FindPipelineMatrix;
import com.winning.ihs.agentrt.find.bench.runner.FindStrategies;
import com.winning.ihs.agentrt.find.bench.runner.SearchStrategy;
import com.winning.ihs.agentrt.find.model.SearchEngine;

import java.util.List;

/**
 * Find 管道 Benchmark — 跑 P0～P9 + P-OPT 矩阵，输出最优管道报告。
 */
public final class FindPipelineBench {

    private FindPipelineBench() {}

    public static EvalReport runClasspath(String resourcePath) {
        GoldenDatasetLoader loader = new GoldenDatasetLoader();
        EvalDataset dataset = loader.loadFromClasspath(resourcePath);
        return run(dataset);
    }

    public static EvalReport run(EvalDataset dataset) {
        FindStrategies.Preset preset = mapPreset(dataset.scenario());
        List<SearchStrategy> strategies = FindPipelineMatrix.fullMatrix(preset, dataset.corpus());
        EvalRunner runner = new EvalRunner();
        return runner.compare(strategies, dataset);
    }

    /** 仅评估生产最优管道 P-OPT */
    public static EvalMetrics runOptimal(String resourcePath) {
        GoldenDatasetLoader loader = new GoldenDatasetLoader();
        EvalDataset dataset = loader.loadFromClasspath(resourcePath);
        FindStrategies.Preset preset = mapPreset(dataset.scenario());
        SearchStrategy optimal = FindPipelineMatrix.optimalStrategy(preset, dataset.corpus());
        return new EvalRunner().evaluate(optimal, dataset);
    }

    public static String runAndReport(String resourcePath) {
        EvalReport report = runClasspath(resourcePath);
        return new PipelineEvalReporter().toMarkdown(report);
    }

    /** 生产默认 SearchEngine（P-OPT 配置） */
    public static SearchEngine optimalEngine(String scenario) {
        return FindPipelineMatrix.optimalEngine(mapPreset(scenario));
    }

    private static FindStrategies.Preset mapPreset(String scenario) {
        if (scenario == null) return FindStrategies.Preset.MCP;
        return switch (scenario.toLowerCase()) {
            case "cli" -> FindStrategies.Preset.CLI;
            case "rest" -> FindStrategies.Preset.REST;
            case "skill" -> FindStrategies.Preset.SKILL;
            default -> FindStrategies.Preset.MCP;
        };
    }
}
