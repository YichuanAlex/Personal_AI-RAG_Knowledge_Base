package com.winning.ihs.agentrt.tools.web;

import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * 集成测试 — 直接调用各搜索引擎，获取真实结果。
 * 仅在手动验证时运行，不加入自动化 CI。
 */
class SearchAggregatorIntegrationTest {

    @Test
    void searchRealResults_卫宁健康() {
        doSearch("卫宁健康");
    }

    @Test
    void searchRealResults_长江电力() {
        doSearch("长江电力");
    }

    @Test
    void searchRealResults_人工智能() {
        doSearch("人工智能");
    }

    private void doSearch(String query) {
        EngineSuspendManager mgr = new EngineSuspendManager();
        SearchAggregator aggregator = new SearchAggregator(List.of(
                new BingEngine(mgr),
                new BaiduEngine(mgr),
                new So360Engine(mgr),
                new SogouEngine(mgr)
        ));

        List<SearchResult> results = aggregator.search(query, 8);

        System.out.println("=== Java 聚合搜索结果（" + query + "） ===");
        System.out.println("共 " + results.size() + " 条结果");
        for (int i = 0; i < results.size(); i++) {
            SearchResult r = results.get(i);
            System.out.printf("%d. [%s] %s%n", i + 1, r.getSource(), r.getTitle());
            System.out.printf("   URL: %s%n", r.getUrl());
            System.out.printf("   摘要: %s%n", r.getSnippet().substring(0, Math.min(80, r.getSnippet().length())));
            System.out.println();
        }
    }
}
