package com.winning.ihs.agentrt.find.bench;

import com.winning.ihs.agentrt.find.bench.GoldenDatasetLoader;
import com.winning.ihs.agentrt.find.bench.EvalDataset;
import com.winning.ihs.agentrt.find.bench.EvalMetrics;
import com.winning.ihs.agentrt.find.bench.EvalReport;
import com.winning.ihs.agentrt.find.bench.RestSearchEvalReporter;
import com.winning.ihs.agentrt.find.bench.EvalRunner;
import com.winning.ihs.agentrt.find.bench.SearchStrategy;
import com.winning.ihs.agentrt.find.engine.SearchResult;
import com.winning.ihs.agentrt.rest.loader.RestFindSearch;
import com.winning.ihs.agentrt.rest.loader.RestGoldenBridge;
import com.winning.ihs.agentrt.rest.loader.RestSearchDocumentAdapter;
import com.winning.ihs.agentrt.rest.loader.RestSearchIndex;
import com.winning.ihs.agentrt.rest.model.RestToolInfo;

import java.util.List;

/**
 * REST 生产接入评测 — 旧 RestSearchIndex vs find P-OPT（RestPartitionSearchIndex）。
 */
public final class RestSearchBench {

    private RestSearchBench() {}

    public static EvalReport runClasspath(String resourcePath) {
        GoldenDatasetLoader loader = new GoldenDatasetLoader();
        EvalDataset dataset = loader.loadFromClasspath(resourcePath);
        return run(dataset);
    }

    public static EvalReport run(EvalDataset dataset) {
        return run(dataset, new EvalRunner());
    }

    public static EvalReport run(EvalDataset dataset, EvalRunner runner) {
        List<RestToolInfo> tools = RestGoldenBridge.toRestToolInfos(dataset.corpus());
        RestFindSearch findSearch = RestFindSearch.build(tools);
        return runner.compare(List.of(
                legacyStrategy(tools),
                productionStrategy(findSearch)
        ), dataset);
    }

    public static EvalMetrics runProductionOptimal(String resourcePath) {
        GoldenDatasetLoader loader = new GoldenDatasetLoader();
        EvalDataset dataset = loader.loadFromClasspath(resourcePath);
        return runProductionOptimal(dataset);
    }

    public static EvalMetrics runProductionOptimal(EvalDataset dataset) {
        List<RestToolInfo> tools = RestGoldenBridge.toRestToolInfos(dataset.corpus());
        RestFindSearch findSearch = RestFindSearch.build(tools);
        return new EvalRunner().evaluate(productionStrategy(findSearch), dataset);
    }

    public static String runAndReport(String resourcePath) {
        return new RestSearchEvalReporter().toMarkdown(runClasspath(resourcePath));
    }

    private static SearchStrategy legacyStrategy(List<RestToolInfo> tools) {
        return new SearchStrategy() {
            @Override
            public String name() {
                return "REST-Legacy";
            }

            @Override
            public void prepare() {}

            @Override
            public List<SearchResult> search(String query, int topK) {
                return RestSearchIndex.searchLegacyScored(tools, query, topK).stream()
                        .map(s -> new SearchResult(
                                RestSearchDocumentAdapter.toDocument(s.info()), s.score()))
                        .toList();
            }
        };
    }

    private static SearchStrategy productionStrategy(RestFindSearch findSearch) {
        return new SearchStrategy() {
            @Override
            public String name() {
                return "REST-P-OPT";
            }

            @Override
            public void prepare() {
                findSearch.prepare();
            }

            @Override
            public List<SearchResult> search(String query, int topK) {
                return findSearch.search(query, topK);
            }
        };
    }
}
