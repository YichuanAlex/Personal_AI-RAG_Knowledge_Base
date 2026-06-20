package com.winning.ihs.agentrt.tools.net;

import com.winning.ihs.agentrt.tools.base.ToolInfo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.client.RestClientException;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * 网页搜索工具 — 1:1 镜像 TS agent/tools/net/WebSearchTool.ts。
 */
public class WebSearchTool extends NetBaseTool {

    private static final String PROMPT_EN =
            "- Search the web using Exa AI - performs real-time web searches and can scrape content from specific URLs\n" +
            "- Provides up-to-date information for current events and recent data\n" +
            "- Supports configurable result counts and returns the content from the most relevant websites\n" +
            "- Use this tool for accessing information beyond knowledge cutoff\n" +
            "- Searches are performed automatically within a single API call\n\n" +
            "Usage notes:\n" +
            "  - Supports live crawling modes: 'fallback' (backup if cached unavailable) or 'preferred' (prioritize live crawling)\n" +
            "  - Search types: 'auto' (balanced), 'fast' (quick results), 'deep' (comprehensive search)\n" +
            "  - Configurable context length for optimal LLM integration\n" +
            "  - Domain filtering and advanced search options available";

    private static final String PROMPT_ZH =
            "- 使用 Exa AI 搜索网页 — 执行实时网络搜索，可抓取特定 URL 的内容\n" +
            "- 为当前事件和最新数据提供最新信息\n" +
            "- 支持配置结果数量，返回最相关网站的内容\n" +
            "- 使用此工具获取超出知识截止日期的信息\n" +
            "- 搜索在单次 API 调用中自动执行\n\n" +
            "使用说明：\n" +
            "  - 支持实时抓取模式：'fallback'（缓存不可用时回退）或 'preferred'（优先实时抓取）\n" +
            "  - 搜索类型：'auto'（平衡）、'fast'（快速结果）、'deep'（全面搜索）\n" +
            "  - 可配置上下文长度，优化 LLM 集成\n" +
            "  - 支持域名过滤和高级搜索选项";

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }


    @Override
    public ToolInfo info() {
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }


    public WebSearchTool() { INSTANCE = this; }
    public static volatile WebSearchTool INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(WebSearchTool.class);

    /** SearXNG JSON API 地址 */
    private static final String SEARXNG_BASE_URL = "http://127.0.0.1:9999"; // SearXNG 搜索服务地址
    private static final int DEFAULT_NUM_RESULTS = 8; // 默认返回结果数量

    private final RestTemplate restTemplate = NetHttpTemplates.create(); // HTTP 客户端（带超时）
    @Tool(name = "websearch", description = "搜索网页获取最新信息。支持配置结果数量、搜索类型。")
    public Map<String, Object> webSearch(
            @ToolParam(description = "搜索查询字符串", required = true)
            String query,
            @ToolParam(description = "返回结果数量（默认: 8）", required = false)
            Integer numResults,
            @ToolParam(description = "实时抓取模式: 'fallback'（缓存不可用时回退）或 'preferred'（优先实时抓取）", required = false)
            String livecrawl,
            @ToolParam(description = "搜索类型: 'auto'（平衡, 默认）, 'fast'（快速）, 'deep'（全面）", required = false)
            String type,
            @ToolParam(description = "上下文最大字符数（默认: 10000）", required = false)
            Integer contextMaxCharacters) {

        log.info("=== Tool call: websearch === query={}", query);

        if (query == null || query.isBlank()) {
            return Map.of("error", "query is required");
        }

        try {
            String searchUrl = SEARXNG_BASE_URL + "/search?q=" +
                    URLEncoder.encode(query, StandardCharsets.UTF_8) +
                    "&format=json";

            @SuppressWarnings("unchecked")
            Map<String, Object> response = restTemplate.getForObject(searchUrl, Map.class);

            if (response == null) {
                return Map.of(
                        "output", "No search results found. Please try a different query.",
                        "title", "Web search: " + query,
                        "metadata", Map.of()
                );
            }

            // 格式化 SearXNG 结果为文本
            StringBuilder output = new StringBuilder();
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> results = (List<Map<String, Object>>) response.getOrDefault("results", List.of());
            int max = numResults != null ? numResults : DEFAULT_NUM_RESULTS;

            int count = 0;
            for (Map<String, Object> r : results) {
                if (count >= max) break;
                String title = String.valueOf(r.getOrDefault("title", ""));
                String url = String.valueOf(r.getOrDefault("url", ""));
                String snippet = String.valueOf(r.getOrDefault("content", ""));
                output.append("## ").append(title).append("\n");
                output.append("URL: ").append(url).append("\n");
                output.append(snippet).append("\n\n");
                count++;
            }

            return Map.of(
                    "output", output.toString(),
                    "title", "Web search: " + query,
                    "metadata", Map.of("query", query, "results", count)
            );
        } catch (RestClientException e) {
            log.error("websearch HTTP error: {}", e.getMessage());
            return Map.of(
                    "output", "搜索服务暂时不可用（SearXNG 未响应）。请稍后重试或尝试其他查询。",
                    "title", "Web search: " + query,
                    "metadata", Map.of("error", e.getMessage())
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