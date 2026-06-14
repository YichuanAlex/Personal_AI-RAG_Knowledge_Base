package com.winning.ihs.agentrt.find.engine;

import com.winning.ihs.agentrt.find.engine.L1CompositeTokenizer;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class L2QueryExpanderTest {

    private final L2QueryExpander expander = L2QueryExpander.defaults();
    private final L1CompositeTokenizer tokenizer = L1CompositeTokenizer.defaultTokenizer();

    @Test
    void expandsChineseStockKlineQuery() {
        List<String> tokens = expander.tokenizeAndExpand("查询A股日K线", tokenizer);
        assertThat(tokens).contains("daily", "kline", "a-stock");
    }

    @Test
    void expandsPatientRecordSynonym() {
        List<String> tokens = expander.tokenizeAndExpand("查病人病历", tokenizer);
        assertThat(tokens).contains("patient", "record");
    }

    @Test
    void expandsAccountBalanceQuery() {
        List<String> tokens = expander.tokenizeAndExpand("账户余额查询", tokenizer);
        assertThat(tokens).contains("account", "balance");
    }

    @Test
    void expandsDataCenterPowerStatus() {
        List<String> tokens = expander.tokenizeAndExpand("数据中心 电源 状态", tokenizer);
        assertThat(tokens).contains("data", "center", "power", "status");
    }
}
