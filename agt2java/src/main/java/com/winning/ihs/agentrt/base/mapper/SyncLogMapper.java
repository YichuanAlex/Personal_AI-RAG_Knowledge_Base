package com.winning.ihs.agentrt.base.mapper;

import com.winning.ihs.agentrt.base.model.SyncLog;
import org.apache.ibatis.annotations.*;
import java.util.List;

/**
    * 同步日志 Mapper — agentrt_sync_log 表的 CRUD 操作
 */
@Mapper
public interface SyncLogMapper {

    String CHAR19 = "com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler";

    /** 按 ID 查询同步日志 */
    @Select("SELECT * FROM agentrt_sync_log WHERE id = #{id}")
    SyncLog getById(@Param("id") int id);

    /** 查询最近的同步日志 */
    @Select("SELECT * FROM agentrt_sync_log ORDER BY started_at DESC LIMIT #{limit}")
    List<SyncLog> listRecent(@Param("limit") int limit);

    /** 插入一条同步日志（自增主键回写） */
    @Insert("INSERT INTO agentrt_sync_log (sync_type, total_count, add_count, update_count, lock_count, error_message, started_at, finished_at) " +
            "VALUES (#{syncType}, #{totalCount}, #{addCount}, #{updateCount}, #{lockCount}, #{errorMessage}, " +
            "#{startedAt, typeHandler=" + CHAR19 + "}, #{finishedAt, typeHandler=" + CHAR19 + "})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(SyncLog syncLog);
}