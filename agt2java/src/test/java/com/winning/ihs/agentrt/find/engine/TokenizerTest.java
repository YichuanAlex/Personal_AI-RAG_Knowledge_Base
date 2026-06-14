package com.winning.ihs.agentrt.find.engine;

import com.winning.ihs.agentrt.find.engine.L1ChineseCharTokenizer;
import com.winning.ihs.agentrt.find.engine.L1CompositeTokenizer;
import com.winning.ihs.agentrt.find.engine.L1JiebaTokenizer;
import com.winning.ihs.agentrt.find.engine.L1SimpleTokenizer;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TokenizerTest {

    @Test
    void simpleTokenizerSplitsBySpaceAndPunctuation() {
        L1SimpleTokenizer tokenizer = new L1SimpleTokenizer();
        List<String> tokens = tokenizer.tokenize("query A-stock, daily kline");
        // 连字符也是分隔符，A-stock → a + stock
        assertThat(tokens).contains("query", "a", "stock", "daily", "kline");
    }

    @Test
    void chineseCharTokenizerExtractsSingleChars() {
        L1ChineseCharTokenizer tokenizer = new L1ChineseCharTokenizer();
        List<String> tokens = tokenizer.tokenize("查询A股");
        assertThat(tokens).contains("查", "询", "股");
    }

    @Test
    void jiebaTokenizerSegmentsChineseForSearch() {
        L1JiebaTokenizer tokenizer = new L1JiebaTokenizer();
        List<String> tokens = tokenizer.tokenize("查询A股日K线");
        assertThat(tokens).contains("查询", "a股", "日", "k", "线");
    }

    @Test
    void compositeTokenizerCombinesSimpleAndJieba() {
        L1CompositeTokenizer tokenizer = L1CompositeTokenizer.defaultTokenizer();
        List<String> tokens = tokenizer.tokenize("查询A股日K线");
        assertThat(tokens).isNotEmpty();
        assertThat(tokens).contains("查询", "a股", "日", "k", "线");
    }

    @Test
    void compositeTokenizerSplitsEnglishSnakeCase() {
        L1CompositeTokenizer tokenizer = L1CompositeTokenizer.defaultTokenizer();
        List<String> tokens = tokenizer.tokenize("get_daily_kline");
        assertThat(tokens).contains("get", "daily", "kline");
    }

    @Test
    void compositeTokenizerHandlesEmptyInput() {
        L1CompositeTokenizer tokenizer = L1CompositeTokenizer.defaultTokenizer();
        assertThat(tokenizer.tokenize("")).isEmpty();
        assertThat(tokenizer.tokenize(null)).isEmpty();
    }

    @Test
    void chineseCharTokenizerDetectsChinese() {
        assertThat(L1ChineseCharTokenizer.containsChinese("hello")).isFalse();
        assertThat(L1ChineseCharTokenizer.containsChinese("查询")).isTrue();
        assertThat(L1ChineseCharTokenizer.isChinese('查')).isTrue();
        assertThat(L1ChineseCharTokenizer.isChinese('A')).isFalse();
    }
}
