package com.winning.ihs.agentrt.find;

import com.winning.ihs.agentrt.find.token.ChineseCharTokenizer;
import com.winning.ihs.agentrt.find.token.CompositeTokenizer;
import com.winning.ihs.agentrt.find.token.JiebaTokenizer;
import com.winning.ihs.agentrt.find.token.SimpleTokenizer;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TokenizerTest {

    @Test
    void simpleTokenizerSplitsBySpaceAndPunctuation() {
        SimpleTokenizer tokenizer = new SimpleTokenizer();
        List<String> tokens = tokenizer.tokenize("query A-stock, daily kline");
        // 连字符也是分隔符，A-stock → a + stock
        assertThat(tokens).contains("query", "a", "stock", "daily", "kline");
    }

    @Test
    void chineseCharTokenizerExtractsSingleChars() {
        ChineseCharTokenizer tokenizer = new ChineseCharTokenizer();
        List<String> tokens = tokenizer.tokenize("查询A股");
        assertThat(tokens).contains("查", "询", "股");
    }

    @Test
    void jiebaTokenizerSegmentsChineseForSearch() {
        JiebaTokenizer tokenizer = new JiebaTokenizer();
        List<String> tokens = tokenizer.tokenize("查询A股日K线");
        assertThat(tokens).contains("查询", "a股", "日", "k", "线");
    }

    @Test
    void compositeTokenizerCombinesSimpleAndJieba() {
        CompositeTokenizer tokenizer = CompositeTokenizer.defaultTokenizer();
        List<String> tokens = tokenizer.tokenize("查询A股日K线");
        assertThat(tokens).isNotEmpty();
        assertThat(tokens).contains("查询", "a股", "日", "k", "线");
    }

    @Test
    void compositeTokenizerSplitsEnglishSnakeCase() {
        CompositeTokenizer tokenizer = CompositeTokenizer.defaultTokenizer();
        List<String> tokens = tokenizer.tokenize("get_daily_kline");
        assertThat(tokens).contains("get", "daily", "kline");
    }

    @Test
    void compositeTokenizerHandlesEmptyInput() {
        CompositeTokenizer tokenizer = CompositeTokenizer.defaultTokenizer();
        assertThat(tokenizer.tokenize("")).isEmpty();
        assertThat(tokenizer.tokenize(null)).isEmpty();
    }

    @Test
    void chineseCharTokenizerDetectsChinese() {
        assertThat(ChineseCharTokenizer.containsChinese("hello")).isFalse();
        assertThat(ChineseCharTokenizer.containsChinese("查询")).isTrue();
        assertThat(ChineseCharTokenizer.isChinese('查')).isTrue();
        assertThat(ChineseCharTokenizer.isChinese('A')).isFalse();
    }
}
