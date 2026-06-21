package com.winning.ihs.agentrt.tools.web;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SearchAggregatorTest {

    @Test
    void aggregateResults_fromMultipleEngines() {
        // 用 Mock 引擎测试聚合逻辑
        SearchEngine mockBing = new MockEngine("bing", List.of(
                new SearchResult("Bing Result", "https://example.com/1", "From Bing", "bing"),
                new SearchResult("Bing Only", "https://example.com/bing-only", "Bing exclusive", "bing")
        ));
        SearchEngine mockBaidu = new MockEngine("baidu", List.of(
                new SearchResult("Baidu Result", "https://example.com/1", "From Baidu longer snippet", "baidu"),
                new SearchResult("Baidu Only", "https://example.com/baidu-only", "Baidu exclusive", "baidu")
        ));
        // so360 和 sogou 暂停
        SearchEngine suspendedSo360 = new SuspendedMockEngine("so360");
        SearchEngine suspendedSogou = new SuspendedMockEngine("sogou");

        SearchAggregator aggregator = new SearchAggregator(
                List.of(mockBing, mockBaidu, suspendedSo360, suspendedSogou));

        List<SearchResult> results = aggregator.search("test", 10);

        // 应有 3 条结果（example.com/1 去重后取 Baidu 版本因为 snippet 更长，加上两个 exclusive）
        assertThat(results).hasSize(3);

        // 去重后 example.com/1 应保留 snippet 更长的 Baidu 版本
        SearchResult deduped = results.stream()
                .filter(r -> r.getUrl().contains("example.com/1"))
                .findFirst().orElse(null);
        assertThat(deduped).isNotNull();
        assertThat(deduped.getSource()).isEqualTo("baidu");
        assertThat(deduped.getSnippet()).isEqualTo("From Baidu longer snippet");
    }

    @Test
    void respectResultLimit() {
        SearchEngine mockBing = new MockEngine("bing", List.of(
                new SearchResult("R1", "https://example.com/1", "S1", "bing"),
                new SearchResult("R2", "https://example.com/2", "S2", "bing"),
                new SearchResult("R3", "https://example.com/3", "S3", "bing"),
                new SearchResult("R4", "https://example.com/4", "S4", "bing"),
                new SearchResult("R5", "https://example.com/5", "S5", "bing")
        ));

        SearchAggregator aggregator = new SearchAggregator(List.of(mockBing));
        List<SearchResult> results = aggregator.search("test", 3);
        assertThat(results).hasSize(3);
    }

    @Test
    void prioritySorting_bingBeforeBaidu() {
        SearchEngine mockBing = new MockEngine("bing", List.of(
                new SearchResult("Bing A", "https://a.com", "Snip A", "bing")
        ));
        SearchEngine mockBaidu = new MockEngine("baidu", List.of(
                new SearchResult("Baidu B", "https://b.com", "Snip B", "baidu")
        ));

        SearchAggregator aggregator = new SearchAggregator(List.of(mockBing, mockBaidu));
        List<SearchResult> results = aggregator.search("test", 10);

        assertThat(results).hasSize(2);
        // bing 优先级 0 < baidu 优先级 1，bing 应排前面
        assertThat(results.get(0).getSource()).isEqualTo("bing");
        assertThat(results.get(1).getSource()).isEqualTo("baidu");
    }

    /** Mock 引擎 — 返回固定结果，不被暂停 */
    static class MockEngine implements SearchEngine {
        private final String name;
        private final List<SearchResult> results;

        MockEngine(String name, List<SearchResult> results) {
            this.name = name;
            this.results = results;
        }

        @Override public String name() { return name; }
        @Override public List<SearchResult> search(String query, int count) { return results; }
        @Override public boolean isSuspended() { return false; }
    }

    /** 暂停中的 Mock 引擎 */
    static class SuspendedMockEngine implements SearchEngine {
        private final String name;

        SuspendedMockEngine(String name) { this.name = name; }

        @Override public String name() { return name; }
        @Override public List<SearchResult> search(String query, int count) { return List.of(); }
        @Override public boolean isSuspended() { return true; }
    }
}
