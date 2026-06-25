package com.winning.ihs.agentic.modules.workspace.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

/**
 * Workspace Mapper — agentrt_workspace 表的 CRUD 操作。
 * SQLite-compatible SQL，无 @Mapper 注解，由 @MapperScan 扫描。
 */
public interface AgenticWorkspaceMapper {

    @Select("""
            SELECT * FROM agentrt_workspace
            WHERE userId = #{userId}
            ORDER BY created_at DESC
            """)
    List<Map<String, Object>> listByUserId(@Param("userId") String userId);

    @Select("""
            SELECT * FROM agentrt_workspace
            WHERE directory = #{directory}
            """)
    Map<String, Object> getByDirectory(@Param("directory") String directory);

    @Select("""
            SELECT * FROM agentrt_workspace
            ORDER BY created_at DESC
            """)
    List<Map<String, Object>> listAll();

    @Insert("""
            INSERT INTO agentrt_workspace (id, name, directory, userId, created_at, updated_at)
            VALUES (#{id}, #{name}, #{directory}, #{userId}, #{createdAt}, #{updatedAt})
            """)
    int insert(@Param("id") String id, @Param("name") String name,
               @Param("directory") String directory, @Param("userId") String userId,
               @Param("createdAt") String createdAt, @Param("updatedAt") String updatedAt);

    @Update("""
            UPDATE agentrt_workspace
            SET name = #{name}, updated_at = #{updatedAt}
            WHERE id = #{id}
            """)
    int updateName(@Param("id") String id, @Param("name") String name,
                   @Param("updatedAt") String updatedAt);

    @Delete("""
            DELETE FROM agentrt_workspace WHERE id = #{id}
            """)
    int deleteById(@Param("id") String id);
}
