package com.winning.ihs.agentrt.tools.web;

import com.winning.ihs.agentrt.tools.base.ToolInfo;
import com.winning.ihs.agentrt.tools.base.AbstractAgentTool;
import com.winning.ihs.agentrt.core.config.AgentRTProp;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.List;
import java.util.Map;

/**
 * 网页搜索工具 — 聚合搜索引擎（Bing/百度/360/搜狗）并行搜索，结果去重排序。
 * 原始 TS 镜像：agent/tools/net/WebSearchTool.ts，现替换为内置聚合引擎。
 */
public class WebSearchTool extends AbstractAgentTool {

    private static final String PROMPT_EN =
            "- Search the web using a meta-search engine that aggregates results from multiple sources\n" +
            "- Provides up-to-date information for current events and recent data\n" +
            "- Supports configurable result counts and returns the most relevant websites\n" +
            "- Use this tool for accessing information beyond knowledge cutoff\n" +
            "- Searches are performed in parallel across Bing, Baidu, 360Search, and Sogou\n\n" +
            "Usage notes:\n" +
            "  - Results are deduplicated and sorted by engine priority\n" +
            "  - Engines that encounter captcha are temporarily suspended (auto-resume after 24h)\n" +
            "  - Each engine has a 5-second timeout to avoid blocking the session";

    private static final String PROMPT_ZH =
            "- 使用聚合搜索引擎搜索网页，聚合多个搜索源的结果\n" +
            "- 为当前事件和最新数据提供最新信息\n" +
            "- 支持配置结果数量，返回最相关网站的内容\n" +
            "- 使用此工具获取超出知识截止日期的信息\n" +
            "- 搜索在 Bing、百度、360搜索、搜狗之间并行执行\n\n" +
            "使用说明：\n" +
            "  - 结果去重后按引擎优先级排序\n" +
            "  - 遇到验证码的引擎会暂停 24 小时后自动恢复\n" +
            "  - 每引擎 5 秒超时，避免阻塞会话";

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }

    @Override
    public ToolInfo info() {
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }

    public static volatile WebSearchTool INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(WebSearchTool.class);

    private static final int DEFAULT_NUM_RESULTS = 8;

    /** 聚合搜索引擎实例 */
    private final SearchAggregator aggregator;

    /** 默认构造 — 自动创建聚合引擎配置（4 引擎 + 暂停管理） */
    public WebSearchTool() {
        INSTANCE = this;
        EngineSuspendManager suspendManager = new EngineSuspendManager();
        List<SearchEngine> engines = List.of(
                new BingEngine(suspendManager),
                new BaiduEngine(suspendManager),
                new So360Engine(suspendManager),
                new SogouEngine(suspendManager)
        );
        this.aggregator = new SearchAggregator(engines);
    }

    @Tool(name = "websearch", description = "搜索网页获取最新信息。支持配置结果数量，聚合 Bing/百度/360/搜狗结果。")
    public Map<String, Object> webSearch(
            @ToolParam(description = "搜索查询字符串", required = true)
            String query,
            @ToolParam(description = "返回结果数量（默认: 8）", required = false)
            Integer numResults) {

        log.info("=== Tool call: websearch === query={}", query);

        if (query == null || query.isBlank()) {
            return Map.of("error", "query is required");
        }

        try {
            int max = numResults != null ? numResults : DEFAULT_NUM_RESULTS;
            List<SearchResult> results = aggregator.search(query, max);

            if (results.isEmpty()) {
                return Map.of(
                        "output", "No search results found. Please try a different query.",
                        "title", "Web search: " + query,
                        "metadata", Map.of()
                );
            }

            StringBuilder output = new StringBuilder();
            int count = 0;
            for (SearchResult r : results) {
                if (count >= max) break;
                output.append("## ").append(r.getTitle()).append("\n");
                output.append("URL: ").append(r.getUrl()).append("\n");
                if (r.getSnippet() != null && !r.getSnippet().isEmpty()) {
                    output.append(r.getSnippet()).append("\n");
                }
                output.append("Source: ").append(r.getSource()).append("\n\n");
                count++;
            }

            return Map.of(
                    "output", output.toString(),
                    "title", "Web search: " + query,
                    "metadata", Map.of("query", query, "results", count)
            );
        } catch (Exception e) {
            log.error("websearch unexpected error: {}", e.getMessage());
            return Map.of(
                    "output", "搜索请求失败: " + e.getMessage(),
                    "title", "Web search: " + query,
                    "metadata", Map.of("error", e.getMessage())
            );
        }
    }
}
