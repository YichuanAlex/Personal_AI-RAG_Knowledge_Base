package com.winning.ihs.agentrt.base.mapper;

import com.winning.ihs.agentrt.base.model.Todo;
import org.apache.ibatis.annotations.*;
import java.util.List;

/**
    * Todo Mapper — agentrt_todo 表的 CRUD 操作
    * 支持按 id 单行 UPDATE（前端驱动逐条执行）、INSERT 追加（SessionTodo.add / todo_add）、delete+insert 全量（SessionTodo.update）
 */
@Mapper
public interface TodoMapper {

    String CHAR19 = "com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler";

    /** 按会话 ID 删除所有 todo */
    @Delete("DELETE FROM agentrt_todo WHERE session_id = #{sessionId}")
    void deleteBySession(@Param("sessionId") String sessionId);

    /** 按会话 ID 与 todo id 删除单条 todo */
    @Delete("DELETE FROM agentrt_todo WHERE session_id = #{sessionId} AND id = #{id}")
    int deleteById(@Param("sessionId") String sessionId, @Param("id") String id);

    /** 插入单条 todo（包含 id 和 source） */
    @Insert("INSERT INTO agentrt_todo (id, session_id, content, status, priority, source, position, created_at, updated_at) " +
            "VALUES (#{id}, #{sessionId}, #{content}, #{status}, #{priority}, #{source}, #{position}, " +
            "#{createdAt, typeHandler=" + CHAR19 + "}, #{updatedAt, typeHandler=" + CHAR19 + "})")
    void insert(Todo todo);

    /** 按 id 单行 UPDATE 状态（前端驱动逐条执行的核心方法） */
    @Update("UPDATE agentrt_todo SET status = #{status}, updated_at = #{updatedAt, typeHandler=" + CHAR19 + "} " +
            "WHERE session_id = #{sessionId} AND id = #{id}")
    int updateStatusById(@Param("sessionId") String sessionId,
                         @Param("id") String id,
                         @Param("status") String status,
                         @Param("updatedAt") Long updatedAt);

    /** 按会话 ID 查询所有 todo，按 position 升序排列（包含 id 和 source） */
    @Select("SELECT id, session_id AS sessionId, content, status, priority, source, position, created_at, updated_at " +
            "FROM agentrt_todo WHERE session_id = #{sessionId} ORDER BY position ASC")
    @Results({
        @Result(property = "createdAt", column = "created_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
        @Result(property = "updatedAt", column = "updated_at", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class)
    })
    List<Todo> listBySession(@Param("sessionId") String sessionId);
}