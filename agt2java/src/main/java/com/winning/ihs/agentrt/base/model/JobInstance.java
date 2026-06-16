package com.winning.ihs.agentrt.base.model;

import com.winning.ihs.agentrt.base.convert.Char19TimestampConverter;
import jakarta.persistence.*;

/**
 * 执行器实例心跳 — agentrt_job_instance。
 */
@Entity
@Table(name = "agentrt_job_instance")
public class JobInstance {

    @Id
    @Column(name = "instance_id", nullable = false, length = 128)
    private String instanceId;

    @Column(length = 128)
    private String host;

    @Column
    private Integer port;

    @Column(length = 32)
    private String version;

    @Column(name = "agent_codes_json", columnDefinition = "TEXT")
    private String agentCodesJson;

    @Column(name = "handler_list_json", columnDefinition = "TEXT")
    private String handlerListJson;

    @Column(name = "active_jobs", nullable = false)
    private int activeJobs;

    @Column(name = "active_sessions", nullable = false)
    private int activeSessions;

    @Column(name = "load_pct", nullable = false)
    private int loadPct;

    @Column(nullable = false, length = 16)
    private String status;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "lease_until", nullable = false, columnDefinition = "CHAR(19)")
    private long leaseUntil;

    @Convert(converter = Char19TimestampConverter.class)
    @Column(name = "updated_at", nullable = false, columnDefinition = "CHAR(19)")
    private long updatedAt;

    public JobInstance() { }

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
