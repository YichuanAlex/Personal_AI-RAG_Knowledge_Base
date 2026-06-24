package com.winning.ihs.agentrt.tools.web;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class WebSearchToolSmartSearchTest {

    @Test
    void extractCoreQuery_singleWord_returnsOriginal() {
        assertThat(WebSearchTool.extractCoreQuery("卫宁健康")).isEqualTo("卫宁健康");
    }

    @Test
    void extractCoreQuery_twoWordQuery_returnsFirstWord() {
        // Bing cn 对多关键词查询质量差，只取第一个核心词
        assertThat(WebSearchTool.extractCoreQuery("卫宁健康 公司信息")).isEqualTo("卫宁健康");
    }

    @Test
    void extractCoreQuery_longQuery_returnsFirstWord() {
        assertThat(WebSearchTool.extractCoreQuery("卫宁健康 科技集团 医疗信息化")).isEqualTo("卫宁健康");
    }

    @Test
    void extractCoreQuery_manyWords_returnsFirstWord() {
        assertThat(WebSearchTool.extractCoreQuery("人工智能 最新进展 2024 深度学习")).isEqualTo("人工智能");
    }

    @Test
    void isRelevant_resultsContainKeywords_returnsTrue() {
        List<SearchResult> results = List.of(
                new SearchResult("卫宁健康科技集团简介", "https://a.com", "医疗信息化", "bing"),
                new SearchResult("卫宁健康年报分析", "https://b.com", "公司业绩", "bing"),
                new SearchResult("其他不相关标题", "https://c.com", "无关", "bing")
        );
        assertThat(WebSearchTool.isRelevant(results, "卫宁健康 公司信息")).isTrue();
    }

    @Test
    void isRelevant_noKeywordMatch_returnsFalse() {
        List<SearchResult> results = List.of(
                new SearchResult("卫（汉语文字）_百度百科", "https://a.com", "字典释义", "bing"),
                new SearchResult("简化字「卫」是怎么来的", "https://b.com", "知乎讨论", "bing"),
                new SearchResult("衞_百度百科", "https://c.com", "异体字", "bing")
        );
        assertThat(WebSearchTool.isRelevant(results, "卫宁健康 公司信息")).isFalse();
    }

    @Test
    void isRelevant_emptyResults_returnsFalse() {
        assertThat(WebSearchTool.isRelevant(List.of(), "卫宁健康")).isFalse();
    }

    @Test
    void normalizeUrl_trailingSlash_removed() {
        assertThat(WebSearchTool.normalizeUrl("https://www.winning.com.cn/"))
                .isEqualTo("https://www.winning.com.cn");
    }

    @Test
    void normalizeUrl_httpToHttps() {
        assertThat(WebSearchTool.normalizeUrl("http://example.com/page"))
                .isEqualTo("https://example.com/page");
    }

    @Test
    void normalizeUrl_null_returnsEmpty() {
        assertThat(WebSearchTool.normalizeUrl(null)).isEqualTo("");
    }

    @Test
    void isRelevant_partialKeywordMatch_shortKeywordIgnored() {
        // 短关键词(<2字符)不应算为匹配
        List<SearchResult> results = List.of(
                new SearchResult("卫 字典", "https://a.com", "释义", "bing")
        );
        // "卫" 只有1字符，不应匹配；"公司" 有2字符，标题不含"公司"
        assertThat(WebSearchTool.isRelevant(results, "卫 公司")).isFalse();
    }
}
