package com.winning.ihs.agentrt.core.job.execute;

public record JobResult(Status status, String summary, String errorMessage) {
    public enum Status { SUCCESS, FAIL }

    public static JobResult success(String summary) {
        return new JobResult(Status.SUCCESS, summary, null);
    }

    public static JobResult fail(String message) {
        return new JobResult(Status.FAIL, null, message);
    }
}
