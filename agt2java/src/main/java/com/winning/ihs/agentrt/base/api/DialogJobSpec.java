package com.winning.ihs.agentrt.base.api;

/**
 * dialog 任务 upsert 入参 — UI 与 {@code job_schedule} 工具共用。
 */
public class DialogJobSpec {

    public enum ScheduleMode { CRON, INTERVAL, ONCE }

    private String name;
    private String displayName;
    private String agent;
    private String prompt;
    private String workspaceDirectory;
    private ScheduleMode scheduleMode = ScheduleMode.CRON;
    private String cronExpr;
    private String intervalExpr;
    private Long onceAtMs;
    private Boolean enabled = true;
    /** {@code ui} | {@code conversation} */
    private String origin;
    /** UI 调度表单快照 */
    private java.util.Map<String, Object> scheduleUi;

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public String getAgent() { return agent; }
    public void setAgent(String agent) { this.agent = agent; }
    public String getPrompt() { return prompt; }
    public void setPrompt(String prompt) { this.prompt = prompt; }
    public String getWorkspaceDirectory() { return workspaceDirectory; }
    public void setWorkspaceDirectory(String workspaceDirectory) { this.workspaceDirectory = workspaceDirectory; }
    public ScheduleMode getScheduleMode() { return scheduleMode; }
    public void setScheduleMode(ScheduleMode scheduleMode) { this.scheduleMode = scheduleMode; }
    public String getCronExpr() { return cronExpr; }
    public void setCronExpr(String cronExpr) { this.cronExpr = cronExpr; }
    public String getIntervalExpr() { return intervalExpr; }
    public void setIntervalExpr(String intervalExpr) { this.intervalExpr = intervalExpr; }
    public Long getOnceAtMs() { return onceAtMs; }
    public void setOnceAtMs(Long onceAtMs) { this.onceAtMs = onceAtMs; }
    public Boolean getEnabled() { return enabled; }
    public void setEnabled(Boolean enabled) { this.enabled = enabled; }
    public String getOrigin() { return origin; }
    public void setOrigin(String origin) { this.origin = origin; }
    public java.util.Map<String, Object> getScheduleUi() { return scheduleUi; }
    public void setScheduleUi(java.util.Map<String, Object> scheduleUi) { this.scheduleUi = scheduleUi; }
}
