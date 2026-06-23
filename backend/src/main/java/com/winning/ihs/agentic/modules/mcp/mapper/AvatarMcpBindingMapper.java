package com.winning.ihs.agentic.modules.mcp.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.winning.ihs.agentic.modules.mcp.entity.AvatarMcpBindingEntity;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

public interface AvatarMcpBindingMapper extends BaseMapper<AvatarMcpBindingEntity> {

    @Select("""
            SELECT s.*, b.avatar_instance_mcp_service_id, b.avatar_instance_id, b.is_enabled, b.config AS bind_config, b.bound_at
            FROM agentrt_avatar_instance_mcp_service b
            INNER JOIN agentcc_mcp_service s ON b.mcp_service_id = s.mcp_service_id
            WHERE b.avatar_instance_id = #{avatarInstanceId} AND b.is_del = 0 AND s.is_del = 0
            ORDER BY b.bound_at DESC
            """)
    List<Map> selectAvatarInstanceMcpServices(@Param("avatarInstanceId") String avatarInstanceId);

    @Select("SELECT COUNT(*) FROM agentrt_avatar_instance_mcp_service WHERE avatar_instance_id = #{avatarInstanceId} AND mcp_service_id = #{mcpServiceId} AND is_del = 0")
    int countAvatarMcpBinding(@Param("avatarInstanceId") String avatarInstanceId,
                              @Param("mcpServiceId") Integer mcpServiceId);

    @Update("UPDATE agentrt_avatar_instance_mcp_service SET is_del = 1, modified_at = datetime('now') WHERE avatar_instance_id = #{avatarInstanceId} AND mcp_service_id = #{mcpServiceId}")
    int softDeleteAvatarBinding(@Param("avatarInstanceId") String avatarInstanceId,
                                @Param("mcpServiceId") Integer mcpServiceId);

    @Update("UPDATE agentrt_avatar_instance_mcp_service SET is_del = 1, modified_at = datetime('now') WHERE mcp_service_id = #{mcpServiceId}")
    int softDeleteAvatarBindingsByMcpServiceId(@Param("mcpServiceId") Integer mcpServiceId);

    @Update("UPDATE agentrt_avatar_instance_mcp_service SET is_enabled = #{isEnabled}, modified_at = datetime('now') WHERE avatar_instance_id = #{avatarInstanceId} AND mcp_service_id = #{mcpServiceId} AND is_del = 0")
    int updateAvatarBindingEnabled(@Param("avatarInstanceId") String avatarInstanceId,
                                   @Param("mcpServiceId") Integer mcpServiceId,
                                   @Param("isEnabled") Integer isEnabled);

    @Select("SELECT COUNT(*) FROM agentrt_avatar_instance_mcp_service WHERE mcp_service_id = #{mcpServiceId} AND is_del = 0")
    int countAvatarBindings(@Param("mcpServiceId") Integer mcpServiceId);
}
