package com.winning.ihs.agentrt.core.job.controlplane;

public record JobExecutionReport(
        String executionId,
        String platformTaskId,
        String nodeId,
        String status,
        String resultSummary,
        long durationMs,
        String errorMsg
) {}
