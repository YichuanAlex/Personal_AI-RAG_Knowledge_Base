package com.winning.ihs.agentrt.rag.api;

import java.util.List;

public record DebugRetrieveResult(
        QueryPlan queryPlan,
        List<StageSnapshot> stages
) {
    public record StageSnapshot(
            String stageName,
            Object data
    ) {}

    public record DebugCandidate(
            int rank,
            String chunkId,
            String docId,
            String content,
            double score
    ) {}
}