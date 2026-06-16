package com.winning.ihs.agentrt.base.model;

import com.winning.ihs.agentrt.base.convert.Char19TimestampConverter;
import jakarta.persistence.*;

/**
 * 任务定义 — agentrt_job_def。
 */
@Entity
@Table(name = "agentrt_job_def", indexes = {
        @Index(name = "idx_job_def_next_fire", columnList = "enabled, next_fire_at"),
        @Index(name = "idx_job_def_source_scope", columnList = "source, scope"),
        @Index(name = "idx_job_def_platform", columnList = "platform_task_id")
})
public class JobDef {

    @Id
    @Column(name = "job_key", nullable = false, length = 128)
    private String jobKey;

    @Column(nullable = false, length = 16)
    private String source;

    @Column(nullable = false, length = 128)
    private String scope;

    @Column(nullable = false, length = 64)
    private String name;

    @Column(name = "display_name", length = 128)
    private String displayName;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "executor_group", length = 64)
    private String executorGroup;

    @Column(name = "agent_code", length = 64)
    private String agentCode;

    @Column(nullable = false, length = 64)
    private String handler;

    @Column(name = "run_mode", nullable = false, length = 16)
    private String runMode;

    @Column(name = "params_json", columnDefinition = "TEXT")
    private String paramsJson;

    @Column(name = "trigger_type", nullable = false, length = 16)
    private String triggerType;

    @Column(name = "trigger_expr", length = 128)
    private String triggerExpr;

    @Column(name = "trigger_tz", length = 64)
    private String triggerTz;

    @Column(name = "event_trigger", columnDefinition = "TEXT")
    private String eventTrigger;

    @Column(name = "route_strategy", nullable = false, length = 32)
    private String routeStrategy;

    @Column(name = "misfire_strategy", nullable = false, length = 16)
    private String misfireStrategy;

    @Column(name = "block_strategy", nullable = false, length = 16)
    private String blockStrategy;

    @Column(name = "timeout_sec", nullable = false)
    private int timeoutSec;

    @Column(name = "max_retries", nullable = false)
    private int maxRetries;

    @Column(name = "retry_interval_sec", nullable = false)
    private int retryIntervalSec;

    @Column(length = 128)
    private String owner;

    @Column(name = "alarm_channels_json", columnDefinition = "TEXT")
    private String alarmChannelsJson;

    @Column(name = "child_job_keys", columnDefinition = "TEXT")
    private String childJobKeys;

    @Column(nullable = false)
    private int enabled;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "next_fire_at", nullable = false, columnDefinition = "CHAR(19)")
    private long nextFireAt;

    @Column(nullable = false)
    private int version;

    @Column(name = "platform_task_id", length = 64)
    private String platformTaskId;

    @Column(name = "resource_path", columnDefinition = "TEXT")
    private String resourcePath;

    @Column(length = 64)
    private String checksum;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "created_at", nullable = false, columnDefinition = "CHAR(19)")
    private long createdAt;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "updated_at", nullable = false, columnDefinition = "CHAR(19)")
    private long updatedAt;

    public JobDef() { }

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
