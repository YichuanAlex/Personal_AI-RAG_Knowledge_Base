package com.winning.ihs.agentrt.base.mapper;

import com.winning.ihs.agentrt.base.model.Todo;
import org.apache.ibatis.annotations.*;
import java.util.List;

/**
 * Todo Mapper — agentrt_todo 表的 CRUD 操作，1:1 镜像 TS TodoTable。
 * 对齐 TS 的 delete+insert 策略：每次 update 先清空再重写。
 */
@Mapper
public interface TodoMapper {

    String CHAR19 = "com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler";

    /** 按会话 ID 删除所有 todo */
    @Delete("DELETE FROM agentrt_todo WHERE session_id = #{sessionId}")
    void deleteBySession(@Param("sessionId") String sessionId);

    /** 插入单条 todo */
    @Insert("INSERT INTO agentrt_todo (session_id, content, status, priority, position, created_at, updated_at) " +
            "VALUES (#{sessionId}, #{content}, #{status}, #{priority}, #{position}, " +
            "#{createdAt, typeHandler=" + CHAR19 + "}, #{updatedAt, typeHandler=" + CHAR19 + "})")
    void insert(Todo todo);

    /** 按会话 ID 查询所有 todo，按 position 升序排列 */
    @Select("SELECT session_id AS sessionId, content, status, priority, position, created_at, updated_at " +
            "FROM agentrt_todo WHERE session_id = #{sessionId} ORDER BY position ASC")
    @Results({
        @Result(property = "createdAt", column = "created_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "updatedAt", column = "updated_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class)
    })
    List<Todo> listBySession(@Param("sessionId") String sessionId);
}