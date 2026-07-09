package com.winning.ihs.agentrt.rag.api;

import java.util.List;

/**
 * 检索能力真实执行轨迹 —— S3-D 能力真实性审计契约。
 *
 * <p>只反映"实际执行"，不反映"配置写了/类存在"。status 字段区分
 * ACTIVE / DEGRADED / DISABLED / NOT_TRIGGERED，供前端与 DemoPreflight 消费。</p>
 */
public record RetrievalTrace(
        String query,
        String profile,
        String effectiveMode,
        StageStat dense,
        StageStat lexical,
        RrfStat rrf,
        RerankStat rerank,
        SmallToBigStat smallToBig,
        int finalTopK,
        long totalLatencyMs,
        List<TracedCandidate> candidates
) {
    /** dense / lexical 单路统计。 */
    public record StageStat(boolean executed, int candidateCount, long latencyMs) {}

    /** RRF 融合：真实生效的权重与常数。 */
    public record RrfStat(boolean executed, double k, double denseWeight, double lexicalWeight) {}

    /** 重排状态。RERANK_ACTIVE=真跑；RERANK_DEGRADED=请求了但降级(Noop/异常)；RERANK_DISABLED=未请求。 */
    public record RerankStat(String status, int inputCount, int outputCount, long latencyMs) {
        public static final String ACTIVE = "RERANK_ACTIVE";
        public static final String DEGRADED = "RERANK_DEGRADED";
        public static final String DISABLED = "RERANK_DISABLED";
    }

    /** Small-to-Big 状态。ACTIVE=真触发父块合并；ACTIVE_BUT_NOT_TRIGGERED=启用但本次未触发；DISABLED=未启用。 */
    public record SmallToBigStat(String status, int expandedParentCount) {
        public static final String ACTIVE = "S2B_ACTIVE";
        public static final String NOT_TRIGGERED = "S2B_ACTIVE_BUT_NOT_TRIGGERED";
        public static final String DISABLED = "S2B_DISABLED";
    }

    /** 单个最终候选的全链路排名溯源。rank=-1 表示该阶段未出现。 */
    public record TracedCandidate(
            String id,
            String docId,
            int pageNo,
            List<String> regionIds,
            String headingPath,
            String parentChunkId,
            int denseRank,
            double denseScore,
            int lexicalRank,
            double lexicalScore,
            int rrfRank,
            double rrfScore,
            double denseContribution,
            double lexicalContribution,
            int rerankRank,
            double rerankScore,
            int finalRank,
            List<String> reasonCodes
    ) {}
}
