package com.winning.ihs.agentrt.rag.golden;

import java.util.List;

public record ParseScoreResult(
    String docId,
    boolean parseSuccess,
    double parseSuccessRate,
    double parserErrorVisibleRate,
    double regionRecall,
    double pageMetadataCoverage,
    double anchorHitRate,
    double readingOrderNed,
    double garbledRatio,
    Double tableTeds,
    Double tableTedsS,
    int droppedRegionCount,
    List<String> warnings,
    GateStatus gateStatus,
    List<String> failingThresholds
) {
    public enum GateStatus {
        PASS,
        FAIL
    }
}
