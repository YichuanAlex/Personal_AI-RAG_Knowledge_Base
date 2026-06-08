package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.core.memory.MemoryType;

import java.util.List;
import java.util.stream.Collectors;

/**
    * ConfidenceCalculator 衰减模型 — Phase 5-2
    * decay公式: confidence(t)=init×e^(-λ×age_days)
    * 回弹: 再次引用 → confidence回升至 init×0.8
    * 来源影响: 主动λ额外打折(×0.5), 被动λ不打折(×1.0)
 */
public class ConfidenceCalculator {

    private static final double REINFORCE_FACTOR = 0.8;
    private static final double LAMBDA_DISCOUNT_FACTOR = 0.5; // ACTIVE/FLUSH来源λ打折系数

    /** 计算衰减后的 confidence — 根据source应用lambdaDiscount */
    public static double decay(Memory m) {
        if (m == null) return 0;
        double init = m.getConfidence() != null ? m.getConfidence() : 1.0;
        if (m.getUpdatedAt() == null) return init;

        long ageMs = System.currentTimeMillis() - m.getUpdatedAt();
        double ageDays = ageMs / (24.0 * 60 * 60 * 1000);

        MemoryType type = m.getType();
        double lambda = type != null ? type.getLambda() : MemoryType.PROJECT_FACT.getLambda();

        // lambdaDiscount: ACTIVE/FLUSH来源λ打50%折(衰减更慢), PASSIVE不打折
        MemorySource source = MemorySource.fromString(m.getSource());
        if (source != null && source.isLambdaDiscount()) {
            lambda *= LAMBDA_DISCOUNT_FACTOR;
        }

        return init * Math.exp(-lambda * ageDays);
    }

    /** 回弹 — 再次引用时 confidence回升至 init×0.8 */
    public static double reinforce(double initConfidence) {
        return initConfidence * REINFORCE_FACTOR;
    }

    /** 过滤衰减后低于 minScore 的记忆 */
    public static List<Memory> filterDecayed(List<Memory> memories, double minScore) {
        return memories.stream()
            .filter(m -> decay(m) >= minScore)
            .collect(Collectors.toList());
    }
}