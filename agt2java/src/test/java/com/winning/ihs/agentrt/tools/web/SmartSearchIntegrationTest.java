package com.winning.ihs.agentrt.tools.web;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 集成测试 — 需要网络连接 Bing cn，用于验证 smartSearch 对中文长查询的改善效果。
 * 默认 @Disabled，手动运行时去掉注解。
 */
@Disabled("需要网络连接，手动运行")
class SmartSearchIntegrationTest {

    @Test
    void smartSearch_weiningHealth_returnsCompanyResults() {
        WebSearchTool tool = new WebSearchTool();
        List<SearchResult> results = tool.smartSearch("卫宁健康 公司信息", 8);

        System.out.println("=== smartSearch('卫宁健康 公司信息') 结果 ===");
        for (SearchResult r : results) {
            System.out.println("  " + r.getTitle() + " → " + r.getUrl());
        }

        boolean hasCompanyResult = results.stream()
                .anyMatch(r -> r.getTitle().contains("卫宁") || r.getTitle().contains("Winning"));
        System.out.println("包含公司相关结果: " + hasCompanyResult);
    }

    @Test
    void webSearchTool_fullCall_testOutputFormat() {
        WebSearchTool tool = new WebSearchTool();
        Map<String, Object> result = tool.webSearch("卫宁健康 公司信息", 8);

        String output = (String) result.get("output");
        System.out.println("=== webSearch 输出格式 ===");
        System.out.println(output);
        System.out.println("=== metadata ===");
        System.out.println(result.get("metadata"));

        // 验证新格式：应含 - [Title](URL) Markdown 链接
        assertThat(output).contains("- [");
        assertThat(output).doesNotContain("Source: bing");
        assertThat(output).doesNotContain("URL:");
    }

    @Test
    void directSearch_compareWithoutSmartSearch() {
        EngineSuspendManager mgr = new EngineSuspendManager();
        BingEngine bing = new BingEngine(mgr);
        List<SearchResult> directResults = bing.search("卫宁健康 公司信息", 8);

        System.out.println("=== 直接搜索 '卫宁健康 公司信息'（无优化）=== ");
        for (SearchResult r : directResults) {
            System.out.println("  " + r.getTitle());
        }
    }

    @Test
    void smartSearch_shortQuery_worksNormally() {
        WebSearchTool tool = new WebSearchTool();
        // 短查询词（≤15字符）不触发 smartSearch 优化
        List<SearchResult> results = tool.smartSearch("长江电力", 8);

        System.out.println("=== smartSearch('长江电力') 短查询 ===");
        for (SearchResult r : results) {
            System.out.println("  " + r.getTitle());
        }
    }
}
