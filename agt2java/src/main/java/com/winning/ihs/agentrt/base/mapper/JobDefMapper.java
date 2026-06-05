package com.winning.ihs.agentrt.base.mapper;

import com.winning.ihs.agentrt.base.model.JobDef;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface JobDefMapper {

    String CHAR19 = "com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler";

    @Select("SELECT * FROM agentrt_job_def WHERE job_key = #{jobKey}")
    @Results(id = "jobDefMap", value = {
            @Result(property = "nextFireAt", column = "next_fire_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
            @Result(property = "createdAt", column = "created_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
            @Result(property = "updatedAt", column = "updated_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class)
    })
    JobDef getByKey(@Param("jobKey") String jobKey);

    @Select("SELECT * FROM agentrt_job_def WHERE enabled = 1 AND next_fire_at <= #{beforeMs, typeHandler=" + CHAR19 + "} ORDER BY next_fire_at ASC LIMIT #{limit}")
    @ResultMap("jobDefMap")
    List<JobDef> listDue(@Param("beforeMs") long beforeMs, @Param("limit") int limit);

    @Select("SELECT * FROM agentrt_job_def WHERE scope = #{scope} ORDER BY job_key ASC LIMIT #{limit}")
    @ResultMap("jobDefMap")
    List<JobDef> listByScope(@Param("scope") String scope, @Param("limit") int limit);

    @Update("UPDATE agentrt_job_def SET next_fire_at = #{nextFireAt, typeHandler=" + CHAR19 + "}, updated_at = #{updatedAt, typeHandler=" + CHAR19 + "} WHERE job_key = #{jobKey}")
    int updateNextFire(@Param("jobKey") String jobKey, @Param("nextFireAt") long nextFireAt, @Param("updatedAt") long updatedAt);

    @Insert("INSERT INTO agentrt_job_def (job_key, source, scope, name, display_name, description, executor_group, agent_code, " +
            "handler, run_mode, params_json, trigger_type, trigger_expr, trigger_tz, event_trigger, route_strategy, " +
            "misfire_strategy, block_strategy, timeout_sec, max_retries, retry_interval_sec, owner, alarm_channels_json, " +
            "child_job_keys, enabled, next_fire_at, version, platform_task_id, resource_path, checksum, created_at, updated_at) " +
            "VALUES (#{jobKey}, #{source}, #{scope}, #{name}, #{displayName}, #{description}, #{executorGroup}, #{agentCode}, " +
            "#{handler}, #{runMode}, #{paramsJson}, #{triggerType}, #{triggerExpr}, #{triggerTz}, #{eventTrigger}, #{routeStrategy}, " +
            "#{misfireStrategy}, #{blockStrategy}, #{timeoutSec}, #{maxRetries}, #{retryIntervalSec}, #{owner}, #{alarmChannelsJson}, " +
            "#{childJobKeys}, #{enabled}, #{nextFireAt, typeHandler=" + CHAR19 + "}, #{version}, #{platformTaskId}, #{resourcePath}, #{checksum}, " +
            "#{createdAt, typeHandler=" + CHAR19 + "}, #{updatedAt, typeHandler=" + CHAR19 + "}) " +
            "ON CONFLICT (job_key) DO UPDATE SET " +
            "source = EXCLUDED.source, scope = EXCLUDED.scope, name = EXCLUDED.name, display_name = EXCLUDED.display_name, " +
            "description = EXCLUDED.description, handler = EXCLUDED.handler, run_mode = EXCLUDED.run_mode, params_json = EXCLUDED.params_json, " +
            "trigger_type = EXCLUDED.trigger_type, trigger_expr = EXCLUDED.trigger_expr, trigger_tz = EXCLUDED.trigger_tz, " +
            "route_strategy = EXCLUDED.route_strategy, misfire_strategy = EXCLUDED.misfire_strategy, block_strategy = EXCLUDED.block_strategy, " +
            "timeout_sec = EXCLUDED.timeout_sec, max_retries = EXCLUDED.max_retries, retry_interval_sec = EXCLUDED.retry_interval_sec, " +
            "enabled = EXCLUDED.enabled, next_fire_at = EXCLUDED.next_fire_at, version = EXCLUDED.version, " +
            "resource_path = EXCLUDED.resource_path, checksum = EXCLUDED.checksum, updated_at = EXCLUDED.updated_at")
    void upsert(JobDef def);

    @Update("UPDATE agentrt_job_def SET enabled = #{enabled}, updated_at = #{updatedAt, typeHandler=" + CHAR19 + "} WHERE job_key = #{jobKey}")
    int updateEnabled(@Param("jobKey") String jobKey, @Param("enabled") int enabled, @Param("updatedAt") long updatedAt);

    @Delete("DELETE FROM agentrt_job_def WHERE job_key = #{jobKey}")
    int deleteByKey(@Param("jobKey") String jobKey);
}
