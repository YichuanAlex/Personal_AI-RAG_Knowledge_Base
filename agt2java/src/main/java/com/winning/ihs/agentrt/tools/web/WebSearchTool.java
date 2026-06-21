package com.winning.ihs.agentrt.tools.web;

import com.winning.ihs.agentrt.tools.base.ToolInfo;
import com.winning.ihs.agentrt.tools.base.AbstractAgentTool;
import com.winning.ihs.agentrt.core.config.AgentRTProp;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 网页搜索工具 — Bing cn.bing.com 搜索 + 查询词优化 + 结果去重排序。
 * 原始 TS 镜像：agent/tools/net/WebSearchTool.ts，现替换为内置引擎。
 *
 * 查询词优化策略：
 * - Bing cn 对过长中文查询词（>15字符/含4+关键词）返回质量差，容易只匹配首字
 * - 策略：先用核心关键词搜，结果不足时再用完整查询词补充搜索，最后去重合并
 */
public class WebSearchTool extends AbstractAgentTool {

    private static final String PROMPT_EN =
            "- Search the web using Bing (cn.bing.com)\n" +
            "- Provides up-to-date information for current events and recent data\n" +
            "- Supports configurable result counts and returns the most relevant websites\n" +
            "- Use this tool for accessing information beyond knowledge cutoff\n" +
            "- Works reliably for both Chinese and English queries\n\n" +
            "Usage notes:\n" +
            "  - Returns up to 10 results per search\n" +
            "  - No captcha or anti-bot issues with Bing cn";

    private static final String PROMPT_ZH =
            "- 使用 Bing（cn.bing.com）搜索网页\n" +
            "- 为当前事件和最新数据提供最新信息\n" +
            "- 支持配置结果数量，返回最相关网站的内容\n" +
            "- 使用此工具获取超出知识截止日期的信息\n" +
            "- 中文和英文搜索词均稳定可用\n\n" +
            "使用说明：\n" +
            "  - 每次搜索最多返回 10 条结果\n" +
            "  - Bing cn 无反爬问题，稳定可用";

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

    /** 默认构造 — 只启用 Bing（国内其他引擎均被封：百度 TLS 指纹、360 空壳页面、搜狗 antispider） */
    public WebSearchTool() {
        INSTANCE = this;
        EngineSuspendManager suspendManager = new EngineSuspendManager();
        List<SearchEngine> engines = List.of(
                new BingEngine(suspendManager)
                // 国内引擎当前均被封，代码保留待后续条件改善后启用：
                // new BaiduEngine(suspendManager),   // TLS 指纹被百度识别为 bot
                // new So360Engine(suspendManager),   // 返回空壳反爬页面
                // new SogouEngine(suspendManager)     // 302 重定向 antispider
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
            List<SearchResult> results = smartSearch(query, max);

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
                output.append("- [").append(r.getTitle()).append("](").append(r.getUrl()).append(")\n");
                if (!r.getSnippet().isEmpty()) {
                    output.append("  ").append(r.getSnippet()).append("\n");
                }
                output.append("\n");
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

    /**
     * 智能搜索 — Bing cn 对过长中文查询词搜索质量差（常只匹配首字/首词），
     * 此方法先用核心关键词搜索，如果结果与查询词不相关则再用完整查询词重试。
     */
    List<SearchResult> smartSearch(String query, int max) {
        // Bing cn 对多关键词中文查询质量很差（常只匹配首字/首词）
        // 判断条件：查询词包含空格（即 ≥2 个关键词）→ 需要优化
        String coreQuery = extractCoreQuery(query);
        if (coreQuery.equals(query)) {
            // 单关键词查询，Bing 通常能正确处理，直接搜索
            return aggregator.search(query, max);
        }

        // 多关键词查询：只用第一个核心关键词搜索，结果不足时再用完整查询词补充
        log.info("[smartSearch] 原始查询: '{}', 核心查询: '{}'", query, coreQuery);

        // 先用核心关键词搜索
        List<SearchResult> coreResults = aggregator.search(coreQuery, max);

        // 检查结果相关性：如果核心关键词搜索结果好，直接返回
        if (isRelevant(coreResults, query)) {
            log.info("[smartSearch] 核心查询 '{}' 结果相关（{}条），直接返回", coreQuery, coreResults.size());
            return coreResults;
        }

        // 核心搜索不相关时，用完整查询词再搜一次，合并去重
        log.info("[smartSearch] 核心查询 '{}' 结果不相关，用完整查询词 '{}' 补充搜索", coreQuery, query);
        List<SearchResult> fullResults = aggregator.search(query, max);

        // 合并去重：核心结果优先 + 完整查询结果补充，同 URL 只保留一个
        Set<String> seenUrls = new LinkedHashSet<>();
        List<SearchResult> merged = new ArrayList<>();
        for (SearchResult r : coreResults) {
            String normUrl = normalizeUrl(r.getUrl());
            if (seenUrls.add(normUrl) && merged.size() < max) merged.add(r);
        }
        for (SearchResult r : fullResults) {
            String normUrl = normalizeUrl(r.getUrl());
            if (seenUrls.add(normUrl) && merged.size() < max) merged.add(r);
        }

        log.info("[smartSearch] 合计 {} 条结果（核心 {} + 完整 {} 去重后 {}）",
                coreResults.size() + fullResults.size(), coreResults.size(), fullResults.size(), merged.size());
        return merged;
    }

    /** 提取核心查询词 — 只取查询词的第一个部分（Bing cn 对单核心词搜索质量好） */
    static String extractCoreQuery(String query) {
        String[] parts = query.trim().split("\\s+");
        if (parts.length <= 1) return query;
        return parts[0];
    }

    /** 检查搜索结果是否与原始查询词相关 */
    static boolean isRelevant(List<SearchResult> results, String originalQuery) {
        if (results.isEmpty()) return false;
        // 提取原始查询词的核心字符（去空格）
        String core = originalQuery.replaceAll("\\s+", "");
        // 如果至少有1条结果的标题包含查询词的核心部分，则认为相关
        int relevantCount = 0;
        for (SearchResult r : results) {
            String title = r.getTitle();
            // 检查标题是否包含查询词中的任何非单字关键词
            String[] keywords = originalQuery.trim().split("\\s+");
            for (String kw : keywords) {
                if (kw.length() >= 2 && title.contains(kw)) {
                    relevantCount++;
                    break;
                }
            }
        }
        // 至少 30% 的结果相关即可
        return relevantCount >= Math.max(1, results.size() * 3 / 10);
    }

    static String normalizeUrl(String url) {
        if (url == null) return "";
        url = url.trim();
        if (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        if (url.startsWith("http://")) url = "https://" + url.substring(7);
        return url;
    }
}
