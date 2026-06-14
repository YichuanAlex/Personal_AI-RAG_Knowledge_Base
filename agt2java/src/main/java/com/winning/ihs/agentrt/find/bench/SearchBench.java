package com.winning.ihs.agentrt.find.bench;

import com.winning.ihs.agentrt.find.bench.GoldenDatasetLoader;
import com.winning.ihs.agentrt.find.bench.EvalDataset;
import com.winning.ihs.agentrt.find.bench.EvalReport;
import com.winning.ihs.agentrt.find.bench.EvalReporter;
import com.winning.ihs.agentrt.find.bench.EvalRunner;
import com.winning.ihs.agentrt.find.bench.SearchStrategies;

/**
 * Search 检索 Benchmark 入口 — 加载 golden dataset，跑策略矩阵，输出报告。
 *
 * <pre>
 * EvalReport report = SearchBench.runClasspath(GoldenDatasetLoader.MCP_GOLDEN_CLASSPATH);
 * String markdown = new EvalReporter().toMarkdown(report);
 * </pre>
 */
public final class SearchBench {

    private SearchBench() {}

    /** 从 classpath 加载数据集并运行默认策略矩阵 */
    public static EvalReport runClasspath(String resourcePath) {
        GoldenDatasetLoader loader = new GoldenDatasetLoader();
        EvalDataset dataset = loader.loadFromClasspath(resourcePath);
        return run(dataset);
    }

    /** 对给定数据集运行默认策略矩阵 */
    public static EvalReport run(EvalDataset dataset) {
        SearchStrategies.Preset preset = mapPreset(dataset.scenario());
        EvalRunner runner = new EvalRunner();
        return runner.compare(
                SearchStrategies.defaultMatrix(preset, dataset.corpus()),
                dataset
        );
    }

    /** 运行并返回 Markdown 报告 */
    public static String runAndReport(String resourcePath) {
        EvalReport report = runClasspath(resourcePath);
        return new EvalReporter().toMarkdown(report);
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
