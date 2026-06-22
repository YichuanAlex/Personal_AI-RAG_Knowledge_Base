package com.winning.ihs.agentic.modules.a2ui.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.winning.ihs.agentic.modules.a2ui.entity.AgentA2uiBindingEntity;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

public interface AgentA2uiBindingMapper extends BaseMapper<AgentA2uiBindingEntity> {

    @Select("""
            SELECT t.*, b.agentrt_a2ui_template_id, b.app_agent_id, b.bind_status, b.config AS bind_config
            FROM agentrt_a2ui_template b
            INNER JOIN agentcc_a2ui_template t ON b.template_id = t.template_id
            WHERE b.app_agent_id = #{appAgentId} AND b.is_del = 0 AND t.is_del = 0
            ORDER BY t.sort_order ASC
            """)
    List<Map> selectAppAgentA2uiTemplates(@Param("appAgentId") String appAgentId);

    @Select("""
            SELECT COUNT(*) FROM agentrt_a2ui_template
            WHERE app_agent_id = #{appAgentId} AND template_id = #{templateId} AND is_del = 0
            """)
    int countAppAgentA2uiBinding(@Param("appAgentId") String appAgentId,
                                 @Param("templateId") Integer templateId);

    @Update("""
            UPDATE agentrt_a2ui_template
            SET is_del = 1, modified_at = datetime('now')
            WHERE app_agent_id = #{appAgentId} AND template_id = #{templateId} AND is_del = 0
            """)
    int softDeleteAppAgentBinding(@Param("appAgentId") String appAgentId,
                                  @Param("templateId") Integer templateId);

    @Update("""
            UPDATE agentrt_a2ui_template
            SET is_del = 1, modified_at = datetime('now')
            WHERE template_id = #{templateId} AND is_del = 0
            """)
    int softDeleteAppAgentBindingsByTemplateId(@Param("templateId") Integer templateId);

    @Select("""
            SELECT COUNT(*) FROM agentrt_a2ui_template
            WHERE template_id = #{templateId} AND is_del = 0
            """)
    int countAppAgentBindings(@Param("templateId") Integer templateId);
}
