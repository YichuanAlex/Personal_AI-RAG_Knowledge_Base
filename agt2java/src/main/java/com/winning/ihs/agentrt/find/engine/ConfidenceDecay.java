package com.winning.ihs.agentrt.find.engine;

import com.winning.ihs.agentrt.find.engine.SearchDocument;
import com.winning.ihs.agentrt.find.engine.SearchResult;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 置信度时间衰减 — 泛化自 memory/ConfidenceCalculator。
 * <p>
 * 公式: confidence(t) = init × e^(-λ × age_days)
 * 回弹: reinforce(init) = init × 0.8
 */
public class ConfidenceDecay {

    private static final double REINFORCE_FACTOR = 0.8;

    private final double lambda;
    private final double lambdaDiscountFactor;

    public ConfidenceDecay(double lambda) {
        this(lambda, 0.5);
    }

    public ConfidenceDecay(double lambda, double lambdaDiscountFactor) {
        this.lambda = lambda;
        this.lambdaDiscountFactor = lambdaDiscountFactor;
    }

    /**
     * 计算衰减后的置信度。
     *
     * @param initialConfidence 初始置信度
     * @param timestampMs       文档时间戳（毫秒）
     * @param applyDiscount     是否应用 λ 打折（对应 ACTIVE/FLUSH 来源）
     */
    public double decay(double initialConfidence, long timestampMs, boolean applyDiscount) {
        if (timestampMs <= 0) return initialConfidence;

        long ageMs = System.currentTimeMillis() - timestampMs;
        double ageDays = ageMs / (24.0 * 60 * 60 * 1000.0);

        double effectiveLambda = lambda;
        if (applyDiscount) {
            effectiveLambda *= lambdaDiscountFactor;
        }

        return initialConfidence * Math.exp(-effectiveLambda * ageDays);
    }

    /**
     * 对 SearchDocument 计算衰减分数（使用 timestamp 字段，初始置信度 1.0）。
     */
    public double decayDocument(SearchDocument doc, boolean applyDiscount) {
        if (doc == null) return 0;
        return decay(1.0, doc.getTimestamp(), applyDiscount);
    }

    /** 回弹 — 再次引用时 confidence 回升 */
    public static double reinforce(double initialConfidence) {
        return initialConfidence * REINFORCE_FACTOR;
    }

    /**
     * 过滤衰减后低于 minScore 的结果。
     */
    public List<SearchResult> filterDecayed(List<SearchResult> results, double minScore, boolean applyDiscount) {
        return results.stream()
                .filter(r -> {
                    double decayed = decayDocument(r.document(), applyDiscount);
                    return decayed >= minScore;
                })
                .collect(Collectors.toList());
    }
}
