package com.winning.ihs.agentrt.base.model;

/**
    * 任务定义 — agentrt_job_def
 */
public class JobDef {
    private String jobKey;
    private String source;
    private String scope;
    private String name;
    private String displayName;
    private String description;
    private String executorGroup;
    private String agentCode;
    private String handler;
    private String runMode;
    private String paramsJson;
    private String triggerType;
    private String triggerExpr;
    private String triggerTz;
    private String eventTrigger;
    private String routeStrategy;
    private String misfireStrategy;
    private String blockStrategy;
    private int timeoutSec;
    private int maxRetries;
    private int retryIntervalSec;
    private String owner;
    private String alarmChannelsJson;
    private String childJobKeys;
    private int enabled;
    private long nextFireAt;
    private int version;
    private String platformTaskId;
    private String resourcePath;
    private String checksum;
    private long createdAt;
    private long updatedAt;

    public String getJobKey() { return jobKey; }
    public void setJobKey(String jobKey) { this.jobKey = jobKey; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public String getScope() { return scope; }
    public void setScope(String scope) { this.scope = scope; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getExecutorGroup() { return executorGroup; }
    public void setExecutorGroup(String executorGroup) { this.executorGroup = executorGroup; }
    public String getAgentCode() { return agentCode; }
    public void setAgentCode(String agentCode) { this.agentCode = agentCode; }
    public String getHandler() { return handler; }
    public void setHandler(String handler) { this.handler = handler; }
    public String getRunMode() { return runMode; }
    public void setRunMode(String runMode) { this.runMode = runMode; }
    public String getParamsJson() { return paramsJson; }
    public void setParamsJson(String paramsJson) { this.paramsJson = paramsJson; }
    public String getTriggerType() { return triggerType; }
    public void setTriggerType(String triggerType) { this.triggerType = triggerType; }
    public String getTriggerExpr() { return triggerExpr; }
    public void setTriggerExpr(String triggerExpr) { this.triggerExpr = triggerExpr; }
    public String getTriggerTz() { return triggerTz; }
    public void setTriggerTz(String triggerTz) { this.triggerTz = triggerTz; }
    public String getEventTrigger() { return eventTrigger; }
    public void setEventTrigger(String eventTrigger) { this.eventTrigger = eventTrigger; }
    public String getRouteStrategy() { return routeStrategy; }
    public void setRouteStrategy(String routeStrategy) { this.routeStrategy = routeStrategy; }
    public String getMisfireStrategy() { return misfireStrategy; }
    public void setMisfireStrategy(String misfireStrategy) { this.misfireStrategy = misfireStrategy; }
    public String getBlockStrategy() { return blockStrategy; }
    public void setBlockStrategy(String blockStrategy) { this.blockStrategy = blockStrategy; }
    public int getTimeoutSec() { return timeoutSec; }
    public void setTimeoutSec(int timeoutSec) { this.timeoutSec = timeoutSec; }
    public int getMaxRetries() { return maxRetries; }
    public void setMaxRetries(int maxRetries) { this.maxRetries = maxRetries; }
    public int getRetryIntervalSec() { return retryIntervalSec; }
    public void setRetryIntervalSec(int retryIntervalSec) { this.retryIntervalSec = retryIntervalSec; }
    public String getOwner() { return owner; }
    public void setOwner(String owner) { this.owner = owner; }
    public String getAlarmChannelsJson() { return alarmChannelsJson; }
    public void setAlarmChannelsJson(String alarmChannelsJson) { this.alarmChannelsJson = alarmChannelsJson; }
    public String getChildJobKeys() { return childJobKeys; }
    public void setChildJobKeys(String childJobKeys) { this.childJobKeys = childJobKeys; }
    public int getEnabled() { return enabled; }
    public void setEnabled(int enabled) { this.enabled = enabled; }
    public long getNextFireAt() { return nextFireAt; }
    public void setNextFireAt(long nextFireAt) { this.nextFireAt = nextFireAt; }
    public int getVersion() { return version; }
    public void setVersion(int version) { this.version = version; }
    public String getPlatformTaskId() { return platformTaskId; }
    public void setPlatformTaskId(String platformTaskId) { this.platformTaskId = platformTaskId; }
    public String getResourcePath() { return resourcePath; }
    public void setResourcePath(String resourcePath) { this.resourcePath = resourcePath; }
    public String getChecksum() { return checksum; }
    public void setChecksum(String checksum) { this.checksum = checksum; }
    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }
    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }
}
