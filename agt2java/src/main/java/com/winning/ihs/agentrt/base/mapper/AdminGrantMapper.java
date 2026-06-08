package com.winning.ihs.agentrt.base.mapper;

import org.apache.ibatis.annotations.*;
import java.util.List;
import java.util.Map;

/**
    * AdminGrant Mapper — agentrt_admin_grant 表的 CRUD 操作
 */
@Mapper
public interface AdminGrantMapper {

    public static AdminGrantMapper INSTANCE = null;

    @Select("SELECT * FROM agentrt_admin_grant WHERE user_id = #{userId}")
    Map<String, Object> getByUserId(@Param("userId") String userId);

    @Select("SELECT * FROM agentrt_admin_grant ORDER BY created_at DESC")
    List<Map<String, Object>> listAll();

    @Insert("INSERT INTO agentrt_admin_grant (user_id, granted_by, created_at, updated_at) " +
            "VALUES (#{userId}, #{grantedBy}, #{createdAt}, #{updatedAt}) " +
            "ON CONFLICT (user_id) DO UPDATE SET granted_by=#{grantedBy}, updated_at=#{updatedAt}")
    void upsert(@Param("userId") String userId, @Param("grantedBy") String grantedBy,
                @Param("createdAt") long createdAt, @Param("updatedAt") long updatedAt);

    @Delete("DELETE FROM agentrt_admin_grant WHERE user_id = #{userId}")
    void delete(@Param("userId") String userId);
}
