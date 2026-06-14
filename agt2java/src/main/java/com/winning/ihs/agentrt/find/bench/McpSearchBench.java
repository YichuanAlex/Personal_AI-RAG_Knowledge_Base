package com.winning.ihs.agentrt.find.bench;

import com.winning.ihs.agentrt.core.mcpsdk.McpToolInfo;
import com.winning.ihs.agentrt.find.bench.GoldenDatasetLoader;
import com.winning.ihs.agentrt.find.bench.EvalDataset;
import com.winning.ihs.agentrt.find.bench.EvalMetrics;
import com.winning.ihs.agentrt.find.bench.EvalReport;
import com.winning.ihs.agentrt.find.bench.ToolSearchEvalReporter;
import com.winning.ihs.agentrt.find.bench.EvalRunner;
import com.winning.ihs.agentrt.find.bench.SearchStrategy;
import com.winning.ihs.agentrt.find.engine.SearchResult;
import com.winning.ihs.agentrt.tools.mcp.McpFindSearch;
import com.winning.ihs.agentrt.tools.mcp.McpGoldenBridge;
import com.winning.ihs.agentrt.tools.mcp.McpLegacySearch;

import java.util.List;

/** MCP 生产接入评测 — Legacy vs P-OPT */
public final class McpSearchBench {

    private McpSearchBench() {}

    public static EvalReport runClasspath(String resourcePath) {
        GoldenDatasetLoader loader = new GoldenDatasetLoader();
        EvalDataset dataset = loader.loadFromClasspath(resourcePath);
        return run(dataset);
    }

    public static EvalReport run(EvalDataset dataset) {
        return run(dataset, new EvalRunner());
    }

    public static EvalReport run(EvalDataset dataset, EvalRunner runner) {
        List<McpToolInfo> tools = McpGoldenBridge.toMcpToolInfos(dataset.corpus());
        McpFindSearch findSearch = McpFindSearch.build(tools);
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
        List<McpToolInfo> tools = McpGoldenBridge.toMcpToolInfos(dataset.corpus());
        McpFindSearch findSearch = McpFindSearch.build(tools);
        return new EvalRunner().evaluate(productionStrategy(findSearch), dataset);
    }

    public static String runAndReport(String resourcePath) {
        return new ToolSearchEvalReporter("MCP").toMarkdown(runClasspath(resourcePath));
    }

    private static SearchStrategy legacyStrategy(List<McpToolInfo> tools) {
        return new SearchStrategy() {
            @Override
            public String name() {
                return "MCP-Legacy";
            }

            @Override
            public void prepare() {}

            @Override
            public List<SearchResult> search(String query, int topK) {
                return McpLegacySearch.search(tools, query, topK);
            }
        };
    }

    private static SearchStrategy productionStrategy(McpFindSearch findSearch) {
        return new SearchStrategy() {
            @Override
            public String name() {
                return "MCP-P-OPT";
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
