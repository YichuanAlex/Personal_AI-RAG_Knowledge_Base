package com.winning.ihs.agentrt.base.mapper;

import org.apache.ibatis.annotations.*;
import java.util.List;
import java.util.Map;

/**
    * LoginLog Mapper — agentrt_login_log 表的 CRUD 操作
 */
@Mapper
public interface LoginLogMapper {

    public static LoginLogMapper INSTANCE = null;

    @Insert("INSERT INTO agentrt_login_log (user_id, ip, user_agent, created_at) " +
            "VALUES (#{userId}, #{ip}, #{userAgent}, #{createdAt})")
    void insert(@Param("userId") String userId, @Param("ip") String ip,
                @Param("userAgent") String userAgent, @Param("createdAt") long createdAt);

    @Select("SELECT * FROM agentrt_login_log WHERE user_id = #{userId} ORDER BY created_at DESC LIMIT #{limit}")
    List<Map<String, Object>> listByUser(@Param("userId") String userId, @Param("limit") int limit);

    @Select("SELECT * FROM agentrt_login_log ORDER BY created_at DESC LIMIT #{limit}")
    List<Map<String, Object>> listRecent(@Param("limit") int limit);
}
