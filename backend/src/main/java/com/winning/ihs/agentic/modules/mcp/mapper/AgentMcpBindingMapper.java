package com.winning.ihs.agentic.modules.mcp.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.winning.ihs.agentic.modules.mcp.entity.AgentMcpBindingEntity;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

public interface AgentMcpBindingMapper extends BaseMapper<AgentMcpBindingEntity> {

    @Select("""
            SELECT s.*, b.app_agent_mcp_service_id, b.app_agent_id, b.config AS bind_config, b.is_enabled
            FROM agentrt_mcp b
            INNER JOIN agentcc_mcp_service s ON b.mcp_service_id = s.mcp_service_id
            WHERE b.app_agent_id = #{appAgentId} AND b.is_del = 0 AND s.is_del = 0
            ORDER BY s.created_at DESC
            """)
    List<Map> selectAppAgentMcpServices(@Param("appAgentId") String appAgentId);

    @Select("SELECT COUNT(*) FROM agentrt_mcp WHERE app_agent_id = #{appAgentId} AND mcp_service_id = #{mcpServiceId} AND is_del = 0")
    int countAppAgentMcpBinding(@Param("appAgentId") String appAgentId,
                                @Param("mcpServiceId") Integer mcpServiceId);

    @Update("UPDATE agentrt_mcp SET is_del = 1, modified_at = datetime('now') WHERE app_agent_id = #{appAgentId} AND mcp_service_id = #{mcpServiceId}")
    int softDeleteAppAgentBinding(@Param("appAgentId") String appAgentId,
                                  @Param("mcpServiceId") Integer mcpServiceId);

    @Update("UPDATE agentrt_mcp SET is_del = 1, modified_at = datetime('now') WHERE mcp_service_id = #{mcpServiceId}")
    int softDeleteAppAgentBindingsByMcpServiceId(@Param("mcpServiceId") Integer mcpServiceId);

    @Select("SELECT COUNT(*) FROM agentrt_mcp WHERE mcp_service_id = #{mcpServiceId} AND is_del = 0")
    int countAppAgentBindings(@Param("mcpServiceId") Integer mcpServiceId);
}
