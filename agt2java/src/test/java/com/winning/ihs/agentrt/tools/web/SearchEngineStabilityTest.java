package com.winning.ihs.agentrt.tools.web;

import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * 反爬稳定性压力测试 — 多轮搜索不同关键词，检验各引擎是否被封/暂停。
 * 仅在手动验证时运行，不加入自动化 CI。
 */
class SearchEngineStabilityTest {

    private final EngineSuspendManager mgr = new EngineSuspendManager();
    private final SearchAggregator aggregator = new SearchAggregator(List.of(
            new BingEngine(mgr),
            new So360Engine(mgr),
            new SogouEngine(mgr)
    ));

    @Test
    void round1() { doSearch("卫宁健康"); }

    @Test
    void round2() { doSearch("长江电力"); }

    @Test
    void round3() { doSearch("人工智能最新进展"); }

    @Test
    void round4() { doSearch("Spring Boot微服务架构设计"); }

    @Test
    void round5() { doSearch("上海天气预报"); }

    private void doSearch(String query) {
        List<SearchResult> results = aggregator.search(query, 8);
        System.out.println("=== 搜索: " + query + " ===");
        System.out.println("共 " + results.size() + " 条结果 | 搜狗暂停=" + mgr.isSuspended("sogou") + " | 360暂停=" + mgr.isSuspended("so360"));
        for (SearchResult r : results) {
            System.out.printf("  [%s] %s%n    URL: %s%n    摘要: %s%n%n",
                    r.getSource(), r.getTitle(),
                    r.getUrl(),
                    r.getSnippet().substring(0, Math.min(60, r.getSnippet().length())));
        }
        // 检查引擎状态
        System.out.println("  ── 引擎状态 ──");
        System.out.println("  bing:  暂停=" + mgr.isSuspended("bing"));
        System.out.println("  so360: 暂停=" + mgr.isSuspended("so360"));
        System.out.println("  sogou: 暂停=" + mgr.isSuspended("sogou"));
        System.out.println();
    }
}
