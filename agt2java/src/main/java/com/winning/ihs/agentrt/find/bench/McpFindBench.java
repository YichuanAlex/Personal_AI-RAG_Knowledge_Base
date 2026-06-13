package com.winning.ihs.agentrt.find.bench;

import com.winning.ihs.agentrt.core.mcpsdk.McpToolInfo;
import com.winning.ihs.agentrt.find.bench.loader.GoldenDatasetLoader;
import com.winning.ihs.agentrt.find.bench.model.EvalDataset;
import com.winning.ihs.agentrt.find.bench.model.EvalMetrics;
import com.winning.ihs.agentrt.find.bench.model.EvalReport;
import com.winning.ihs.agentrt.find.bench.report.ToolFindEvalReporter;
import com.winning.ihs.agentrt.find.bench.runner.EvalRunner;
import com.winning.ihs.agentrt.find.bench.runner.SearchStrategy;
import com.winning.ihs.agentrt.find.model.SearchResult;
import com.winning.ihs.agentrt.tools.mcp.McpFindSearch;
import com.winning.ihs.agentrt.tools.mcp.McpGoldenBridge;
import com.winning.ihs.agentrt.tools.mcp.McpLegacySearch;

import java.util.List;

/** MCP 生产接入评测 — Legacy vs P-OPT */
public final class McpFindBench {

    private McpFindBench() {}

    public static EvalReport runClasspath(String resourcePath) {
        GoldenDatasetLoader loader = new GoldenDatasetLoader();
        EvalDataset dataset = loader.loadFromClasspath(resourcePath);
        return run(dataset);
    }

    public static EvalReport run(EvalDataset dataset) {
        List<McpToolInfo> tools = McpGoldenBridge.toMcpToolInfos(dataset.corpus());
        EvalRunner runner = new EvalRunner();
        McpFindSearch findSearch = McpFindSearch.build(tools);
        return runner.compare(List.of(
                legacyStrategy(tools),
                productionStrategy(findSearch)
        ), dataset);
    }

    public static EvalMetrics runProductionOptimal(String resourcePath) {
        GoldenDatasetLoader loader = new GoldenDatasetLoader();
        EvalDataset dataset = loader.loadFromClasspath(resourcePath);
        List<McpToolInfo> tools = McpGoldenBridge.toMcpToolInfos(dataset.corpus());
        McpFindSearch findSearch = McpFindSearch.build(tools);
        return new EvalRunner().evaluate(productionStrategy(findSearch), dataset);
    }

    public static String runAndReport(String resourcePath) {
        return new ToolFindEvalReporter("MCP").toMarkdown(runClasspath(resourcePath));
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
