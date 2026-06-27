package com.winning.ihs.agentrt.base.mapper;

import com.winning.ihs.agentrt.base.model.JobTodo;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface JobTodoMapper {

    String CHAR19 = "com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler";

    @Insert("INSERT INTO agentrt_job_todo (id, job_key, fire_at, status, trigger_mode, executor_id, claimed_at, started_at, " +
            "finished_at, duration_ms, attempt, shard_index, shard_total, params_snapshot, result_summary, error_message, " +
            "token_json, parent_todo_id, created_at) VALUES (#{id}, #{jobKey}, #{fireAt, typeHandler=" + CHAR19 + "}, #{status}, #{triggerMode}, #{executorId}, " +
            "#{claimedAt, typeHandler=" + CHAR19 + "}, #{startedAt, typeHandler=" + CHAR19 + "}, #{finishedAt, typeHandler=" + CHAR19 + "}, #{durationMs}, #{attempt}, #{shardIndex}, #{shardTotal}, #{paramsSnapshot}, " +
            "#{resultSummary}, #{errorMessage}, #{tokenJson}, #{parentTodoId}, #{createdAt, typeHandler=" + CHAR19 + "})")
    void insert(JobTodo todo);

    @Select("SELECT id FROM agentrt_job_todo WHERE status = 'pending' AND fire_at <= #{nowMs, typeHandler=" + CHAR19 + "} ORDER BY fire_at ASC LIMIT #{limit} FOR UPDATE SKIP LOCKED")
    List<String> selectClaimableIds(@Param("nowMs") long nowMs, @Param("limit") int limit);

    @Update("UPDATE agentrt_job_todo SET status = 'running', executor_id = #{executorId}, claimed_at = #{claimedAt, typeHandler=" + CHAR19 + "}, " +
            "started_at = #{startedAt, typeHandler=" + CHAR19 + "} WHERE id = #{id} AND status = 'pending'")
    int claimById(@Param("id") String id, @Param("executorId") String executorId,
                  @Param("claimedAt") long claimedAt, @Param("startedAt") long startedAt);

    @Update("UPDATE agentrt_job_todo SET status = #{status}, finished_at = #{finishedAt, typeHandler=" + CHAR19 + "}, duration_ms = #{durationMs}, " +
            "result_summary = #{resultSummary}, error_message = #{errorMessage}, token_json = #{tokenJson} WHERE id = #{id}")
    int updateTerminal(@Param("id") String id, @Param("status") String status, @Param("finishedAt") long finishedAt,
                       @Param("durationMs") Long durationMs, @Param("resultSummary") String resultSummary,
                       @Param("errorMessage") String errorMessage, @Param("tokenJson") String tokenJson);

    @Update("UPDATE agentrt_job_todo SET status = 'pending', fire_at = #{fireAt, typeHandler=" + CHAR19 + "}, attempt = #{attempt}, " +
            "executor_id = NULL, claimed_at = NULL, started_at = NULL, error_message = #{errorMessage} WHERE id = #{id}")
    int rescheduleForRetry(@Param("id") String id, @Param("fireAt") long fireAt, @Param("attempt") int attempt,
                           @Param("errorMessage") String errorMessage);

    @Select("SELECT COUNT(*) FROM agentrt_job_todo WHERE job_key = #{jobKey} AND status IN ('pending', 'running')")
    int countActiveByJobKey(@Param("jobKey") String jobKey);

    @Select("SELECT * FROM agentrt_job_todo WHERE job_key = #{jobKey} AND status = 'running'")
    @Results(id = "jobTodoMap", value = {
            @Result(property = "fireAt", column = "fire_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
            @Result(property = "claimedAt", column = "claimed_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
            @Result(property = "startedAt", column = "started_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
            @Result(property = "finishedAt", column = "finished_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
            @Result(property = "createdAt", column = "created_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class)
    })
    List<JobTodo> listRunningByJobKey(@Param("jobKey") String jobKey);

    @Select("SELECT COUNT(*) FROM agentrt_job_todo WHERE status = 'pending'")
    int countPending();

    @Select("SELECT * FROM agentrt_job_todo WHERE id = #{id}")
    @ResultMap("jobTodoMap")
    JobTodo getById(@Param("id") String id);

    @Select("SELECT * FROM agentrt_job_todo WHERE status = 'running'")
    @ResultMap("jobTodoMap")
    List<JobTodo> listRunning();

    @Select("SELECT t.id AS id, t.job_key AS jobKey, t.fire_at AS fireAt, t.status AS status, t.trigger_mode AS triggerMode, " +
            "t.executor_id AS executorId, t.claimed_at AS claimedAt, t.started_at AS startedAt, t.finished_at AS finishedAt, " +
            "t.duration_ms AS durationMs, t.attempt AS attempt, t.shard_index AS shardIndex, t.shard_total AS shardTotal, " +
            "t.params_snapshot AS paramsSnapshot, t.result_summary AS resultSummary, t.error_message AS errorMessage, " +
            "t.token_json AS tokenJson, t.parent_todo_id AS parentTodoId, t.created_at AS createdAt " +
            "FROM agentrt_job_todo t LEFT JOIN agentrt_job_instance i ON t.executor_id = i.instance_id " +
            "WHERE t.status = 'running' AND (t.executor_id IS NULL OR TRIM(t.executor_id) = '' " +
            "OR i.instance_id IS NULL OR i.status <> 'ONLINE' OR i.lease_until < #{nowMs, typeHandler=" + CHAR19 + "})")
    @Results(value = {
            @Result(property = "fireAt", column = "fireAt", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
            @Result(property = "claimedAt", column = "claimedAt", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
            @Result(property = "startedAt", column = "startedAt", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
            @Result(property = "finishedAt", column = "finishedAt", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
            @Result(property = "createdAt", column = "createdAt", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class)
    })
    List<JobTodo> listOrphanRunning(@Param("nowMs") long nowMs);

    @Update("UPDATE agentrt_job_todo SET status = 'pending', fire_at = #{fireAt, typeHandler=" + CHAR19 + "}, " +
            "executor_id = NULL, claimed_at = NULL, started_at = NULL, error_message = #{errorMessage} " +
            "WHERE id = #{id} AND status = 'running'")
    int recoverOrphanToPending(@Param("id") String id, @Param("fireAt") long fireAt,
                               @Param("errorMessage") String errorMessage);

    @Update("UPDATE agentrt_job_todo SET status = #{status} WHERE id = #{id}")
    int updateStatus(@Param("id") String id, @Param("status") String status);

    @Select("SELECT * FROM agentrt_job_todo WHERE job_key = #{jobKey} AND status = 'pending'")
    @ResultMap("jobTodoMap")
    List<JobTodo> listPendingByJobKey(@Param("jobKey") String jobKey);

    @Select("SELECT * FROM agentrt_job_todo WHERE job_key = #{jobKey} ORDER BY created_at DESC LIMIT #{limit}")
    @ResultMap("jobTodoMap")
    List<JobTodo> listByJobKey(@Param("jobKey") String jobKey, @Param("limit") int limit);

    @Select("SELECT COUNT(*) FROM agentrt_job_todo WHERE job_key = #{jobKey} " +
            "AND status IN ('completed','failed','killed','timeout')")
    int countFinishedByJobKey(@Param("jobKey") String jobKey);

    @Delete("DELETE FROM agentrt_job_todo WHERE job_key = #{jobKey}")
    int deleteByJobKey(@Param("jobKey") String jobKey);

    @Delete("DELETE FROM agentrt_job_todo WHERE status IN ('completed','failed','killed','timeout') " +
            "AND finished_at < #{beforeMs, typeHandler=" + CHAR19 + "}")
    int purgeTerminalBefore(@Param("beforeMs") long beforeMs);
}
