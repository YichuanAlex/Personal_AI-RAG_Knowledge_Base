package com.winning.ihs.agentrt.find.engine;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class L2QueryExpanderTest {

    private final L1CompositeTokenizer tokenizer = L1CompositeTokenizer.defaultTokenizer();

    @Test
    void expandsChineseStockKlineQuery() {
        L2QueryExpander expander = L2QueryExpander.forMcp();
        List<String> tokens = expander.tokenizeAndExpand("查询A股日K线", tokenizer);
        assertThat(tokens).contains("daily", "kline", "stock");
    }

    @Test
    void expandsPatientRecordSynonym() {
        L2QueryExpander expander = L2QueryExpander.forMcp();
        List<String> tokens = expander.tokenizeAndExpand("查病人病历", tokenizer);
        assertThat(tokens).contains("patient", "record");
    }

    @Test
    void expandsAccountBalanceQuery() {
        L2QueryExpander expander = L2QueryExpander.forMcp();
        List<String> tokens = expander.tokenizeAndExpand("账户余额查询", tokenizer);
        assertThat(tokens).contains("account", "balance");
    }

    @Test
    void expandsDataCenterPowerStatus() {
        L2QueryExpander expander = L2QueryExpander.forMcp();
        List<String> tokens = expander.tokenizeAndExpand("数据中心 电源 状态", tokenizer);
        assertThat(tokens).contains("data", "center", "power", "status");
    }

    @Test
    void expandsRestDepartmentQuery() {
        L2QueryExpander expander = L2QueryExpander.forRest();
        List<String> tokens = expander.tokenizeAndExpand("查科室列表", tokenizer);
        assertThat(tokens).contains("department", "dept", "list");
    }
}
