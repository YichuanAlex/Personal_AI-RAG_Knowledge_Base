package com.winning.ihs.agentrt.base.mapper;

import com.winning.ihs.agentrt.base.model.JobLog;
import org.apache.ibatis.annotations.*;
import java.util.List;

/**
    * 定时任务日志 Mapper — agentrt_job_log 表的 CRUD 操作
 */
@Mapper
public interface JobLogMapper {

    String CHAR19 = "com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler";

    /** 静态实例引用，供非 Spring 管理类访问 */
    JobLogMapper INSTANCE = null;

    /** 按 ID 查询定时任务日志 */
    @Select("SELECT * FROM agentrt_job_log WHERE id = #{id}")
    JobLog getById(@Param("id") String id);

    /** 按服务名查询最近的任务日志 */
    @Select("SELECT * FROM agentrt_job_log WHERE service = #{service} ORDER BY created_at DESC LIMIT #{limit}")
    List<JobLog> listByService(@Param("service") String service, @Param("limit") int limit);

    /** 插入一条定时任务日志 */
    @Insert("INSERT INTO agentrt_job_log (id, service, level, message, extra, todo_id, job_key, created_at) " +
            "VALUES (#{id}, #{service}, #{level}, #{message}, #{extra}, #{todoId}, #{jobKey}, #{createdAt, typeHandler=" + CHAR19 + "})")
    void insert(JobLog jobLog);
}