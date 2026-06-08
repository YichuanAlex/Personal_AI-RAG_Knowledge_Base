package com.winning.ihs.agentrt.chat.compact;

/**
    * 质量校验结果 — 压缩后对结果进行四项质量校验的输出封装
    * <p>
    * 四项校验：
    * 1. 完整性：tool_use/tool_result 配对不被拆分
    * 2. Tail 保护：最近 tailProtection 条消息完整保留
    * 3. 覆盖度：原始消息中的关键意图关键词覆盖率 ≥ keywordCoverageRatio
    * 4. Token：压缩后 token 估算 < autocompactThreshold
 */
public class QualityCheckResult {

    /** 总体是否通过 */
    private final boolean passed;

    /** 完整性校验（tool_use/tool_result 配对不拆分） */
    private final boolean integrityPassed;

    /** Tail 保护校验（最近 N 条完整保留） */
    private final boolean tailProtectionPassed;

    /** 覆盖度校验（关键词覆盖率 ≥ 阈值） */
    private final boolean coveragePassed;

    /** Token 校验（压缩后 tokens < 阈值） */
    private final boolean tokenBudgetPassed;

    /** 实际覆盖率 */
    private final double coverageRatio;

    /** 原始消息数 */
    private final int originalMessageCount;

    /** 压缩后消息数 */
    private final int compactedMessageCount;

    /** 压缩后估算 tokens */
    private final int estimatedTokensAfter;

    /** 阈值 tokens */
    private final int thresholdTokens;

    /**
        * 构造质量校验结果
        * @param passed              总体是否通过
        * @param integrityPassed     完整性校验
        * @param tailProtectionPassed Tail 保护校验
        * @param coveragePassed      覆盖度校验
        * @param tokenBudgetPassed   Token 校验
        * @param coverageRatio       实际覆盖率
        * @param originalMessageCount 原始消息数
        * @param compactedMessageCount 压缩后消息数
        * @param estimatedTokensAfter 压缩后估算 tokens
        * @param thresholdTokens     阈值 tokens
     */
    public QualityCheckResult(boolean passed, boolean integrityPassed, boolean tailProtectionPassed,
                               boolean coveragePassed, boolean tokenBudgetPassed, double coverageRatio,
                               int originalMessageCount, int compactedMessageCount,
                               int estimatedTokensAfter, int thresholdTokens) {
        this.passed = passed;
        this.integrityPassed = integrityPassed;
        this.tailProtectionPassed = tailProtectionPassed;
        this.coveragePassed = coveragePassed;
        this.tokenBudgetPassed = tokenBudgetPassed;
        this.coverageRatio = coverageRatio;
        this.originalMessageCount = originalMessageCount;
        this.compactedMessageCount = compactedMessageCount;
        this.estimatedTokensAfter = estimatedTokensAfter;
        this.thresholdTokens = thresholdTokens;
    }

    /**
        * 返回校验摘要字符串
        * <p>
        * 包含每项校验的通过/失败状态、覆盖率数值、消息数量变化、
        * token 估算和阈值等关键信息
        * @return 校验摘要
     */
    public String summary() {
        StringBuilder sb = new StringBuilder();
        sb.append("质量校验结果: ").append(passed ? "通过" : "失败").append("\n");
        sb.append("  完整性: ").append(integrityPassed ? "通过" : "失败").append("\n");
        sb.append("  Tail保护: ").append(tailProtectionPassed ? "通过" : "失败").append("\n");
        sb.append("  覆盖度: ").append(coveragePassed ? "通过" : "失败")
                .append(" (").append(String.format("%.2f", coverageRatio * 100)).append("%)").append("\n");
        sb.append("  Token: ").append(tokenBudgetPassed ? "通过" : "失败")
                .append(" (").append(estimatedTokensAfter).append("/").append(thresholdTokens).append(")").append("\n");
        sb.append("  消息数: ").append(originalMessageCount).append(" → ").append(compactedMessageCount);
        return sb.toString();
    }

    // ===== getters =====

    public boolean isPassed() {
        return passed;
    }

    public boolean isIntegrityPassed() {
        return integrityPassed;
    }

    public boolean isTailProtectionPassed() {
        return tailProtectionPassed;
    }

    public boolean isCoveragePassed() {
        return coveragePassed;
    }

    public boolean isTokenBudgetPassed() {
        return tokenBudgetPassed;
    }

    public double getCoverageRatio() {
        return coverageRatio;
    }

    public int getOriginalMessageCount() {
        return originalMessageCount;
    }

    public int getCompactedMessageCount() {
        return compactedMessageCount;
    }

    public int getEstimatedTokensAfter() {
        return estimatedTokensAfter;
    }

    public int getThresholdTokens() {
        return thresholdTokens;
    }
}