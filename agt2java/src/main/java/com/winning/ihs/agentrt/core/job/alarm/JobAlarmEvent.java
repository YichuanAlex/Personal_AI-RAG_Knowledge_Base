package com.winning.ihs.agentrt.core.job.alarm;

public record JobAlarmEvent(
        String jobKey,
        String todoId,
        String owner,
        String message,
        long durationMs,
        int attempt
) {}
