package com.winning.ihs.agentrt.find.bench.model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 多策略评估报告。
 */
public record EvalReport(EvalDataset dataset, List<EvalMetrics> strategyResults) {

    public EvalReport {
        strategyResults = strategyResults != null ? List.copyOf(strategyResults) : List.of();
    }

    /** 按 FindScore 降序排列的策略结果 */
    public List<EvalMetrics> rankedByFindScore() {
        List<EvalMetrics> sorted = new ArrayList<>(strategyResults);
        sorted.sort(Comparator.comparingDouble(EvalMetrics::findScore).reversed());
        return sorted;
    }

    public EvalMetrics best() {
        return rankedByFindScore().isEmpty() ? null : rankedByFindScore().get(0);
    }
}
