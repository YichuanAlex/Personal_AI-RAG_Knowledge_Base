package com.winning.ihs.agentrt.find.bench;

import com.winning.ihs.agentrt.find.bench.loader.GoldenDatasetLoader;
import com.winning.ihs.agentrt.find.bench.model.EvalDataset;
import com.winning.ihs.agentrt.find.bench.model.EvalReport;
import com.winning.ihs.agentrt.find.bench.report.EvalReporter;
import com.winning.ihs.agentrt.find.bench.runner.EvalRunner;
import com.winning.ihs.agentrt.find.bench.runner.FindStrategies;

/**
 * Find 检索 Benchmark 入口 — 加载 golden dataset，跑策略矩阵，输出报告。
 *
 * <pre>
 * EvalReport report = FindBench.runClasspath("find/bench/mcp.golden.yaml");
 * String markdown = new EvalReporter().toMarkdown(report);
 * </pre>
 */
public final class FindBench {

    private FindBench() {}

    /** 从 classpath 加载数据集并运行默认策略矩阵 */
    public static EvalReport runClasspath(String resourcePath) {
        GoldenDatasetLoader loader = new GoldenDatasetLoader();
        EvalDataset dataset = loader.loadFromClasspath(resourcePath);
        return run(dataset);
    }

    /** 对给定数据集运行默认策略矩阵 */
    public static EvalReport run(EvalDataset dataset) {
        FindStrategies.Preset preset = mapPreset(dataset.scenario());
        EvalRunner runner = new EvalRunner();
        return runner.compare(
                FindStrategies.defaultMatrix(preset, dataset.corpus()),
                dataset
        );
    }

    /** 运行并返回 Markdown 报告 */
    public static String runAndReport(String resourcePath) {
        EvalReport report = runClasspath(resourcePath);
        return new EvalReporter().toMarkdown(report);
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
