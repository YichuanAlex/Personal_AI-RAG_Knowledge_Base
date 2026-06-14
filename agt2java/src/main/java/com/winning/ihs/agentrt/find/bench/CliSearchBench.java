package com.winning.ihs.agentrt.find.bench;

import com.winning.ihs.agentrt.find.bench.GoldenDatasetLoader;
import com.winning.ihs.agentrt.find.bench.EvalDataset;
import com.winning.ihs.agentrt.find.bench.EvalMetrics;
import com.winning.ihs.agentrt.find.bench.EvalReport;
import com.winning.ihs.agentrt.find.bench.ToolSearchEvalReporter;
import com.winning.ihs.agentrt.find.bench.EvalRunner;
import com.winning.ihs.agentrt.find.bench.SearchStrategy;
import com.winning.ihs.agentrt.find.engine.SearchResult;
import com.winning.ihs.agentrt.tools.cli.CliFindSearch;
import com.winning.ihs.agentrt.tools.cli.CliGoldenBridge;
import com.winning.ihs.agentrt.tools.cli.CliLegacySearch;
import com.winning.ihs.agentrt.tools.cli.CliToolEntry;

import java.util.List;

/** CLI 生产接入评测 — Legacy vs P-OPT */
public final class CliSearchBench {

    private CliSearchBench() {}

    public static EvalReport runClasspath(String resourcePath) {
        GoldenDatasetLoader loader = new GoldenDatasetLoader();
        EvalDataset dataset = loader.loadFromClasspath(resourcePath);
        return run(dataset);
    }

    public static EvalReport run(EvalDataset dataset) {
        return run(dataset, new EvalRunner());
    }

    public static EvalReport run(EvalDataset dataset, EvalRunner runner) {
        List<CliToolEntry> entries = CliGoldenBridge.toCliToolEntries(dataset.corpus());
        CliFindSearch findSearch = CliFindSearch.build(entries);
        return runner.compare(List.of(
                legacyStrategy(entries),
                productionStrategy(findSearch)
        ), dataset);
    }

    public static EvalMetrics runProductionOptimal(String resourcePath) {
        GoldenDatasetLoader loader = new GoldenDatasetLoader();
        EvalDataset dataset = loader.loadFromClasspath(resourcePath);
        return runProductionOptimal(dataset);
    }

    public static EvalMetrics runProductionOptimal(EvalDataset dataset) {
        List<CliToolEntry> entries = CliGoldenBridge.toCliToolEntries(dataset.corpus());
        CliFindSearch findSearch = CliFindSearch.build(entries);
        return new EvalRunner().evaluate(productionStrategy(findSearch), dataset);
    }

    public static String runAndReport(String resourcePath) {
        return new ToolSearchEvalReporter("CLI").toMarkdown(runClasspath(resourcePath));
    }

    private static SearchStrategy legacyStrategy(List<CliToolEntry> entries) {
        return new SearchStrategy() {
            @Override
            public String name() {
                return "CLI-Legacy";
            }

            @Override
            public void prepare() {}

            @Override
            public List<SearchResult> search(String query, int topK) {
                return CliLegacySearch.search(entries, query, topK);
            }
        };
    }

    private static SearchStrategy productionStrategy(CliFindSearch findSearch) {
        return new SearchStrategy() {
            @Override
            public String name() {
                return "CLI-P-OPT";
            }

            @Override
            public void prepare() {}

            @Override
            public List<SearchResult> search(String query, int topK) {
                return findSearch.search(query, topK);
            }
        };
    }
}
