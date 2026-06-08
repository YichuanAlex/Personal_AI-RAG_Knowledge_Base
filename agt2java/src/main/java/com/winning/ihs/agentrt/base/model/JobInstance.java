package com.winning.ihs.agentrt.base.model;

/**
    * 执行器实例心跳 — agentrt_job_instance
 */
public class JobInstance {
    private String instanceId;
    private String host;
    private Integer port;
    private String version;
    private String agentCodesJson;
    private String handlerListJson;
    private int activeJobs;
    private int activeSessions;
    private int loadPct;
    private String status;
    private long leaseUntil;
    private long updatedAt;

    public String getInstanceId() { return instanceId; }
    public void setInstanceId(String instanceId) { this.instanceId = instanceId; }
    public String getHost() { return host; }
    public void setHost(String host) { this.host = host; }
    public Integer getPort() { return port; }
    public void setPort(Integer port) { this.port = port; }
    public String getVersion() { return version; }
    public void setVersion(String version) { this.version = version; }
    public String getAgentCodesJson() { return agentCodesJson; }
    public void setAgentCodesJson(String agentCodesJson) { this.agentCodesJson = agentCodesJson; }
    public String getHandlerListJson() { return handlerListJson; }
    public void setHandlerListJson(String handlerListJson) { this.handlerListJson = handlerListJson; }
    public int getActiveJobs() { return activeJobs; }
    public void setActiveJobs(int activeJobs) { this.activeJobs = activeJobs; }
    public int getActiveSessions() { return activeSessions; }
    public void setActiveSessions(int activeSessions) { this.activeSessions = activeSessions; }
    public int getLoadPct() { return loadPct; }
    public void setLoadPct(int loadPct) { this.loadPct = loadPct; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public long getLeaseUntil() { return leaseUntil; }
    public void setLeaseUntil(long leaseUntil) { this.leaseUntil = leaseUntil; }
    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }
}
