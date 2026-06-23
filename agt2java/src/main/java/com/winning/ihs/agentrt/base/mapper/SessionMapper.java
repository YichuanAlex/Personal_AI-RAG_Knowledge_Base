package com.winning.ihs.agentrt.base.mapper;

import com.winning.ihs.agentrt.base.model.Session;
import org.apache.ibatis.annotations.*;
import java.util.List;

/**
 * Session Mapper — 对齐 TS agentrt_session（含 data JSON 列）。
 *
 * <p>status 语义：0=IDLE(空闲), 1=ACTIVE(忙碌), 5=ARCHIVED(归档)</p>
 */
@Mapper
public interface SessionMapper {

    String CHAR19 = "com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler";

    SessionMapper INSTANCE = null;

    @Select("SELECT * FROM agentrt_session WHERE id = #{id}")
    @Results({
        @Result(property = "createdAt", column = "created_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "updatedAt", column = "updated_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class)
    })
    Session getById(@Param("id") String id);

    /** 批量按 ID 列表查询 — 单条 SQL，避免循环查库 */
    @Select("<script>" +
            "SELECT id, status FROM agentrt_session WHERE id IN " +
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>" +
            "#{id}" +
            "</foreach>" +
            "</script>")
    @Results({
        @Result(property = "createdAt", column = "created_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "updatedAt", column = "updated_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class)
    })
    List<Session> listByIds(@Param("ids") List<String> ids);

    /** 按用户和精确状态列出 */
    @Select("SELECT * FROM agentrt_session WHERE user_id = #{userId} AND status = #{status} ORDER BY updated_at DESC")
    @Results({
        @Result(property = "createdAt", column = "created_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "updatedAt", column = "updated_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class)
    })
    List<Session> listByUser(@Param("userId") String userId, @Param("status") int status);

    /** 按用户列出非归档会话（status != 5） */
    @Select("SELECT * FROM agentrt_session WHERE user_id = #{userId} AND status != 5 ORDER BY updated_at DESC")
    @Results({
        @Result(property = "createdAt", column = "created_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "updatedAt", column = "updated_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class)
    })
    List<Session> listActive(@Param("userId") String userId);

    /** 按目录列出非归档会话（status != 5） */
    @Select("SELECT * FROM agentrt_session WHERE directory = #{directory} AND status != 5 ORDER BY updated_at DESC")
    @Results({
        @Result(property = "createdAt", column = "created_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "updatedAt", column = "updated_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class)
    })
    List<Session> listActiveByDirectory(@Param("directory") String directory);

    @Select("SELECT * FROM agentrt_session WHERE project_id = #{projectId} AND directory = #{directory}")
    @Results({
        @Result(property = "createdAt", column = "created_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "updatedAt", column = "updated_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class)
    })
    List<Session> listByProject(@Param("projectId") String projectId, @Param("directory") String directory);

    /** 列出最近的非归档会话（status != 5） */
    @Select("SELECT * FROM agentrt_session WHERE updated_at >= #{cutoffTime, typeHandler=" + CHAR19 + "} AND status != 5 ORDER BY updated_at DESC LIMIT #{maxResults}")
    @Results({
        @Result(property = "createdAt", column = "created_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "updatedAt", column = "updated_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class)
    })
    List<Session> listRecent(@Param("cutoffTime") long cutoffTime, @Param("maxResults") int maxResults);

    @Insert("INSERT INTO agentrt_session (id, user_id, project_id, directory, title, status, created_at, updated_at, data) " +
            "VALUES (#{id}, #{userId}, #{projectId}, #{directory}, #{title}, #{status}, " +
            "#{createdAt, typeHandler=" + CHAR19 + "}, #{updatedAt, typeHandler=" + CHAR19 + "}, #{data})")
    void insert(Session session);

    @Update("UPDATE agentrt_session SET title = #{title}, status = #{status}, data = #{data}, " +
            "updated_at = #{updatedAt, typeHandler=" + CHAR19 + "} WHERE id = #{id}")
    void update(Session session);

    /** 迁移旧 status 值到新语义 — 批量更新指定旧值到新值，返回受影响行数 */
    @Update("UPDATE agentrt_session SET status = #{newStatus} WHERE status = #{oldStatus}")
    int migrateStatus(@Param("oldStatus") int oldStatus, @Param("newStatus") int newStatus);

    @Select("SELECT * FROM agentrt_session WHERE data IS NOT NULL AND data LIKE CONCAT('%\"parentID\":\"', #{parentId}, '\"%') " +
            "ORDER BY created_at DESC")
    @Results({
        @Result(property = "createdAt", column = "created_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "updatedAt", column = "updated_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class)
    })
    List<Session> listByParent(@Param("parentId") String parentId);

    @Delete("DELETE FROM agentrt_session WHERE id = #{id}")
    void delete(@Param("id") String id);
}
