package com.winning.ihs.agentic.modules.tool.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.winning.ihs.agentic.modules.tool.entity.AvatarToolBindingEntity;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

public interface AvatarToolBindingMapper extends BaseMapper<AvatarToolBindingEntity> {

    @Select("SELECT t.*, b.instance_tool_id, b.avatar_instance_id, b.is_enabled, b.config as bind_config, b.bound_at " +
            "FROM agentrt_avatar_instance_tool b INNER JOIN agentcc_tool t ON b.tool_id = t.tool_id " +
            "WHERE b.avatar_instance_id=#{avatarInstanceId} AND b.is_del=0 AND t.is_del=0 " +
            "ORDER BY b.bound_at DESC")
    List<Map> selectAvatarInstanceTools(Integer avatarInstanceId);

    @Select("SELECT COUNT(*) FROM agentrt_avatar_instance_tool WHERE avatar_instance_id=#{avatarInstanceId} AND tool_id=#{toolId} AND is_del=0")
    int countAvatarToolBinding(Integer avatarInstanceId, Integer toolId);

    @Update("UPDATE agentrt_avatar_instance_tool SET is_del=1 WHERE avatar_instance_id=#{avatarInstanceId} AND tool_id=#{toolId} AND is_del=0")
    int softDeleteAvatarBinding(Integer avatarInstanceId, Integer toolId);

    @Update("UPDATE agentrt_avatar_instance_tool SET is_del=1 WHERE tool_id=#{toolId} AND is_del=0")
    int softDeleteAvatarBindingsByToolId(Integer toolId);

    @Update("UPDATE agentrt_avatar_instance_tool SET is_enabled=#{isEnabled}, modified_at=datetime('now') WHERE avatar_instance_id=#{avatarInstanceId} AND tool_id=#{toolId} AND is_del=0")
    int updateAvatarBindingEnabled(Integer avatarInstanceId, Integer toolId, Integer isEnabled);

    @Select("SELECT COUNT(*) FROM agentrt_avatar_instance_tool WHERE tool_id=#{toolId} AND is_del=0")
    int countAvatarBindings(Integer toolId);
}
