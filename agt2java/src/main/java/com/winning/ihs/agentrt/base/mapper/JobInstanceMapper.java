package com.winning.ihs.agentrt.base.mapper;

import com.winning.ihs.agentrt.base.model.JobInstance;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface JobInstanceMapper {

    String CHAR19 = "com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler";

    @Insert("INSERT INTO agentrt_job_instance (instance_id, host, port, version, agent_codes_json, handler_list_json, " +
            "active_jobs, active_sessions, load_pct, status, lease_until, updated_at) " +
            "VALUES (#{instanceId}, #{host}, #{port}, #{version}, #{agentCodesJson}, #{handlerListJson}, " +
            "#{activeJobs}, #{activeSessions}, #{loadPct}, #{status}, #{leaseUntil, typeHandler=" + CHAR19 + "}, #{updatedAt, typeHandler=" + CHAR19 + "}) " +
            "ON CONFLICT (instance_id) DO UPDATE SET host = EXCLUDED.host, port = EXCLUDED.port, version = EXCLUDED.version, " +
            "agent_codes_json = EXCLUDED.agent_codes_json, handler_list_json = EXCLUDED.handler_list_json, " +
            "active_jobs = EXCLUDED.active_jobs, active_sessions = EXCLUDED.active_sessions, load_pct = EXCLUDED.load_pct, " +
            "status = EXCLUDED.status, lease_until = EXCLUDED.lease_until, updated_at = EXCLUDED.updated_at")
    void upsertHeartbeat(JobInstance instance);

    @Select("SELECT instance_id AS instanceId, host, port, version, agent_codes_json AS agentCodesJson, " +
            "handler_list_json AS handlerListJson, active_jobs AS activeJobs, active_sessions AS activeSessions, " +
            "load_pct AS loadPct, status, lease_until AS leaseUntil, updated_at AS updatedAt " +
            "FROM agentrt_job_instance WHERE status = 'ONLINE' AND lease_until >= #{nowMs, typeHandler=" + CHAR19 + "} ORDER BY instance_id")
    @Results({
            @Result(property = "leaseUntil", column = "leaseUntil", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
            @Result(property = "updatedAt", column = "updatedAt", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class)
    })
    List<JobInstance> listOnline(@Param("nowMs") long nowMs);

    @Update("UPDATE agentrt_job_instance SET status = 'OFFLINE', updated_at = #{updatedAt, typeHandler=" + CHAR19 + "} " +
            "WHERE lease_until < #{nowMs, typeHandler=" + CHAR19 + "} AND status = 'ONLINE'")
    int markOfflineStale(@Param("nowMs") long nowMs, @Param("updatedAt") long updatedAt);
}
