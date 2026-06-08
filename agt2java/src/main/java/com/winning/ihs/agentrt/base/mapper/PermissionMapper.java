package com.winning.ihs.agentrt.base.mapper;

import org.apache.ibatis.annotations.*;
import java.util.Map;

/**
    * Permission Mapper — agentrt_permission 表的 CRUD 操作
    * 以 project_id 为主键存储项目级权限规则集（JSON）
 */
@Mapper
public interface PermissionMapper {

    public static PermissionMapper INSTANCE = null;

    @Select("SELECT * FROM agentrt_permission WHERE project_id = #{projectId}")
    Map<String, Object> getByProjectId(@Param("projectId") String projectId);

    @Insert("INSERT INTO agentrt_permission (project_id, created_at, updated_at, data) " +
            "VALUES (#{projectId}, #{createdAt}, #{updatedAt}, #{data}) " +
            "ON CONFLICT (project_id) DO UPDATE SET data=#{data}, updated_at=#{updatedAt}")
    void upsert(@Param("projectId") String projectId, @Param("createdAt") long createdAt,
                @Param("updatedAt") long updatedAt, @Param("data") String data);

    @Delete("DELETE FROM agentrt_permission WHERE project_id = #{projectId}")
    void delete(@Param("projectId") String projectId);
}
