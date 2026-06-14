package com.winning.ihs.agentrt.find.engine;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FinderLexiconTest {

    @Test
    void eachLexiconLoadsFromClasspath() {
        for (FinderLexicon lexicon : FinderLexicon.values()) {
            L2SynonymDictionary dict = lexicon.load();
            assertThat(dict).isNotNull();
            assertThat(dict.expandToken("查询")).isNotEmpty();
        }
    }

    @Test
    void restLexiconExpandsDepartmentQuery() {
        L2QueryExpander expander = FinderLexicon.REST.expander();
        var tokens = expander.expand("查科室", java.util.List.of("查", "科室"));
        assertThat(tokens).contains("department", "dept");
    }

    @Test
    void mcpLexiconExpandsStockKlineQuery() {
        L2QueryExpander expander = FinderLexicon.MCP.expander();
        var tokens = expander.expand("查询A股日K线", java.util.List.of("查询", "a股", "日", "k线"));
        assertThat(tokens).contains("daily", "kline", "stock");
    }
}
