package com.winning.ihs.agentic.modules.tool.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.winning.ihs.agentic.modules.tool.entity.AgentToolBindingEntity;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

public interface AgentToolBindingMapper extends BaseMapper<AgentToolBindingEntity> {

    @Select("SELECT t.*, b.app_agent_tool_id, b.app_agent_id, b.priority, b.is_required, b.config as bind_config " +
            "FROM agentrt_tool b INNER JOIN agentcc_tool t ON b.tool_id = t.tool_id " +
            "WHERE b.app_agent_id=#{appAgentId} AND b.is_del=0 AND t.is_del=0 " +
            "ORDER BY b.priority ASC")
    List<Map> selectAppAgentTools(Integer appAgentId);

    @Select("SELECT COUNT(*) FROM agentrt_tool WHERE app_agent_id=#{appAgentId} AND tool_id=#{toolId} AND is_del=0")
    int countAppAgentToolBinding(Integer appAgentId, Integer toolId);

    @Update("UPDATE agentrt_tool SET is_del=1 WHERE app_agent_id=#{appAgentId} AND tool_id=#{toolId} AND is_del=0")
    int softDeleteAppAgentBinding(Integer appAgentId, Integer toolId);

    @Update("UPDATE agentrt_tool SET is_del=1 WHERE tool_id=#{toolId} AND is_del=0")
    int softDeleteAppAgentBindingsByToolId(Integer toolId);

    @Select("SELECT COUNT(*) FROM agentrt_tool WHERE tool_id=#{toolId} AND is_del=0")
    int countAppAgentBindings(Integer toolId);
}
