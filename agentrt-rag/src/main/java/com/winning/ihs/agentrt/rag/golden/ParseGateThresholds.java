package com.winning.ihs.agentrt.rag.golden;

public class ParseGateThresholds {

    private ParseGateThresholds() {}

    public static final double PARSE_SUCCESS_RATE_MIN = 0.90;
    public static final double PARSER_ERROR_VISIBLE_RATE_MIN = 1.00;
    public static final double REGION_RECALL_MIN = 0.85;
    public static final double PAGE_METADATA_COVERAGE_MIN = 0.80;
    public static final double ANCHOR_HIT_RATE_MIN = 0.85;
    public static final double GARBLED_RATIO_MAX = 0.10;
    public static final double TABLE_TEDS_MIN = 0.70;
    public static final double TABLE_TEDS_S_MIN = 0.80;
    public static final double READING_ORDER_NED_MIN = 0.80;
    public static final int DROPPED_REGION_COUNT_MAX = 0;
}
