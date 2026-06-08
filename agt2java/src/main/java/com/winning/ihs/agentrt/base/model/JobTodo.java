package com.winning.ihs.agentrt.base.model;

/**
    * 任务实例 — agentrt_job_todo
 */
public class JobTodo {
    private String id;
    private String jobKey;
    private long fireAt;
    private String status;
    private String triggerMode;
    private String executorId;
    private Long claimedAt;
    private Long startedAt;
    private Long finishedAt;
    private Long durationMs;
    private int attempt;
    private int shardIndex;
    private int shardTotal;
    private String paramsSnapshot;
    private String resultSummary;
    private String errorMessage;
    private String tokenJson;
    private String parentTodoId;
    private long createdAt;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getJobKey() { return jobKey; }
    public void setJobKey(String jobKey) { this.jobKey = jobKey; }
    public long getFireAt() { return fireAt; }
    public void setFireAt(long fireAt) { this.fireAt = fireAt; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getTriggerMode() { return triggerMode; }
    public void setTriggerMode(String triggerMode) { this.triggerMode = triggerMode; }
    public String getExecutorId() { return executorId; }
    public void setExecutorId(String executorId) { this.executorId = executorId; }
    public Long getClaimedAt() { return claimedAt; }
    public void setClaimedAt(Long claimedAt) { this.claimedAt = claimedAt; }
    public Long getStartedAt() { return startedAt; }
    public void setStartedAt(Long startedAt) { this.startedAt = startedAt; }
    public Long getFinishedAt() { return finishedAt; }
    public void setFinishedAt(Long finishedAt) { this.finishedAt = finishedAt; }
    public Long getDurationMs() { return durationMs; }
    public void setDurationMs(Long durationMs) { this.durationMs = durationMs; }
    public int getAttempt() { return attempt; }
    public void setAttempt(int attempt) { this.attempt = attempt; }
    public int getShardIndex() { return shardIndex; }
    public void setShardIndex(int shardIndex) { this.shardIndex = shardIndex; }
    public int getShardTotal() { return shardTotal; }
    public void setShardTotal(int shardTotal) { this.shardTotal = shardTotal; }
    public String getParamsSnapshot() { return paramsSnapshot; }
    public void setParamsSnapshot(String paramsSnapshot) { this.paramsSnapshot = paramsSnapshot; }
    public String getResultSummary() { return resultSummary; }
    public void setResultSummary(String resultSummary) { this.resultSummary = resultSummary; }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
    public String getTokenJson() { return tokenJson; }
    public void setTokenJson(String tokenJson) { this.tokenJson = tokenJson; }
    public String getParentTodoId() { return parentTodoId; }
    public void setParentTodoId(String parentTodoId) { this.parentTodoId = parentTodoId; }
    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }
}
