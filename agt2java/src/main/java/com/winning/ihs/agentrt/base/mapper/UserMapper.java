package com.winning.ihs.agentrt.base.mapper;

import org.apache.ibatis.annotations.*;
import java.util.List;
import java.util.Map;

/**
    * User Mapper — agentrt_user 表的 CRUD 操作
 */
@Mapper
public interface UserMapper {

    public static UserMapper INSTANCE = null;

    @Select("SELECT user_code FROM agentcc_users WHERE user_id::text = #{id} AND is_del = 0")
    String getUserCodeById(@Param("id") String id);

    @Select("SELECT * FROM agentrt_user WHERE id = #{id}")
    Map<String, Object> getById(@Param("id") String id);

    @Select("SELECT * FROM agentrt_user WHERE username = #{username}")
    Map<String, Object> getByUsername(@Param("username") String username);

    @Select("SELECT * FROM agentrt_user WHERE status = 1 ORDER BY created_at DESC")
    List<Map<String, Object>> listActive();

    @Insert("INSERT INTO agentrt_user (id, username, password, display_name, role, status, created_at, updated_at, pmis_id, source, employee_code, email, phone, dept_id, dept_name) " +
            "VALUES (#{id}, #{username}, #{password}, #{displayName}, #{role}, #{status}, #{createdAt}, #{updatedAt}, #{pmisId}, #{source}, #{employeeCode}, #{email}, #{phone}, #{deptId}, #{deptName})")
    void insert(@Param("id") String id, @Param("username") String username,
                @Param("password") String password, @Param("displayName") String displayName,
                @Param("role") String role, @Param("status") int status,
                @Param("createdAt") long createdAt, @Param("updatedAt") long updatedAt,
                @Param("pmisId") String pmisId, @Param("source") String source,
                @Param("employeeCode") String employeeCode, @Param("email") String email,
                @Param("phone") String phone, @Param("deptId") String deptId, @Param("deptName") String deptName);

    @Update("UPDATE agentrt_user SET display_name=#{displayName}, role=#{role}, status=#{status}, updated_at=#{updatedAt} WHERE id=#{id}")
    void update(@Param("id") String id, @Param("displayName") String displayName,
                @Param("role") String role, @Param("status") int status, @Param("updatedAt") long updatedAt);

    @Delete("DELETE FROM agentrt_user WHERE id = #{id}")
    void delete(@Param("id") String id);
}
