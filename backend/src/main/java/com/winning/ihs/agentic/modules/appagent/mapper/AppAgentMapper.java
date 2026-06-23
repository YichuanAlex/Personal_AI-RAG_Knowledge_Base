package com.winning.ihs.agentic.modules.appagent.mapper;

import org.apache.ibatis.annotations.*;

import java.util.List;
import java.util.Map;

@Mapper
public interface AppAgentMapper {

    // ── List & Count ──

    @Select("""
            <script>
            SELECT a.app_agent_id, a.agent_name, a.agent_code, a.agent_desc, a.agent_type, a.agent_status,
                   a.health_status, a.bound_system_code, a.bound_system_name, a.bound_system_version,
                   a.icon_config, a.run_mode, a.current_version_id, a.call_count, a.success_rate,
                   a.avg_latency, a.token_consumption, a.created_at, a.modified_at,
                   (SELECT COUNT(*) FROM agentrt_skill WHERE app_agent_id = a.app_agent_id AND is_del = 0) AS skillCount,
                   (SELECT COUNT(*) FROM agentrt_tool WHERE app_agent_id = a.app_agent_id AND is_del = 0) AS toolCount,
                   (SELECT COUNT(*) FROM agentrt_mcp WHERE app_agent_id = a.app_agent_id AND is_del = 0) AS mcpCount,
                   (SELECT COUNT(*) FROM agentrt_a2ui_template WHERE app_agent_id = a.app_agent_id AND is_del = 0) AS a2uiCount
            FROM agentrt_agent a
            WHERE a.is_del = 0
            <if test="keyword != null and keyword != ''">
              AND (a.agent_name LIKE '%' || #{keyword} || '%' OR a.agent_code LIKE '%' || #{keyword} || '%')
            </if>
            <if test="agentStatus != null">
              AND a.agent_status = #{agentStatus}
            </if>
            <if test="boundSystemCode != null and boundSystemCode != ''">
              AND a.bound_system_code = #{boundSystemCode}
            </if>
            ORDER BY a.created_at DESC
            LIMIT #{size} OFFSET #{offset}
            </script>
            """)
    List<Map<String, Object>> selectAgents(@Param("keyword") String keyword,
                                            @Param("agentStatus") Integer agentStatus,
                                            @Param("boundSystemCode") String boundSystemCode,
                                            @Param("size") int size,
                                            @Param("offset") int offset);

    @Select("""
            <script>
            SELECT COUNT(*) FROM agentrt_agent
            WHERE is_del = 0
            <if test="keyword != null and keyword != ''">
              AND (agent_name LIKE '%' || #{keyword} || '%' OR agent_code LIKE '%' || #{keyword} || '%')
            </if>
            <if test="agentStatus != null">
              AND agent_status = #{agentStatus}
            </if>
            <if test="boundSystemCode != null and boundSystemCode != ''">
              AND bound_system_code = #{boundSystemCode}
            </if>
            </script>
            """)
    int countAgents(@Param("keyword") String keyword,
                    @Param("agentStatus") Integer agentStatus,
                    @Param("boundSystemCode") String boundSystemCode);

    // ── Single Agent ──

    @Select("SELECT * FROM agentrt_agent WHERE app_agent_id = #{appAgentId} AND is_del = 0")
    Map<String, Object> selectAgentById(@Param("appAgentId") Long appAgentId);

    @Select("""
            <script>
            SELECT * FROM agentrt_agent
            WHERE agent_code = #{agentCode} AND is_del = 0
            <if test="excludeId != null">
              AND app_agent_id != #{excludeId}
            </if>
            LIMIT 1
            </script>
            """)
    Map<String, Object> selectAgentByCode(@Param("agentCode") String agentCode,
                                          @Param("excludeId") Long excludeId);

    // ── Insert ──

    @Insert("""
            INSERT INTO agentrt_agent (
              agent_name, agent_code, agent_desc, agent_type, agent_status,
              bound_system_code, bound_system_name, bound_system_version,
              icon_config, config, prompt_template, welcome_message, run_mode,
              created_by, modified_by
            ) VALUES (
              #{agentName}, #{agentCode}, #{agentDesc}, #{agentType}, #{agentStatus},
              #{boundSystemCode}, #{boundSystemName}, #{boundSystemVersion},
              #{iconConfig}, #{config}, #{promptTemplate}, #{welcomeMessage}, #{runMode},
              #{createdBy}, #{modifiedBy}
            )
            """)
    @Options(useGeneratedKeys = true, keyProperty = "appAgentId", keyColumn = "app_agent_id")
    int insertAgent(Map<String, Object> payload);

    // ── Update ──

    @Update("""
            <script>
            UPDATE agentrt_agent
            <set>
              <if test="agentName != null">agent_name = #{agentName},</if>
              <if test="agentDesc != null">agent_desc = #{agentDesc},</if>
              <if test="agentType != null">agent_type = #{agentType},</if>
              <if test="promptTemplate != null">prompt_template = #{promptTemplate},</if>
              <if test="welcomeMessage != null">welcome_message = #{welcomeMessage},</if>
              <if test="config != null">config = #{config},</if>
              <if test="iconConfig != null">icon_config = #{iconConfig},</if>
              <if test="boundSystemCode != null">bound_system_code = #{boundSystemCode},</if>
              <if test="boundSystemName != null">bound_system_name = #{boundSystemName},</if>
              <if test="boundSystemVersion != null">bound_system_version = #{boundSystemVersion},</if>
              <if test="runMode != null">run_mode = #{runMode},</if>
              modified_at = datetime('now'),
              modified_by = #{modifiedBy},
            </set>
            WHERE app_agent_id = #{appAgentId} AND is_del = 0
            </script>
            """)
    int updateAgent(Map<String, Object> payload);

    @Update("UPDATE agentrt_agent SET agent_status = #{agentStatus}, modified_at = datetime('now'), modified_by = 'local-user' WHERE app_agent_id = #{appAgentId} AND is_del = 0")
    int updateAgentStatus(@Param("appAgentId") Long appAgentId,
                          @Param("agentStatus") int agentStatus);

    @Update("UPDATE agentrt_agent SET current_version_id = #{versionId}, agent_status = #{agentStatus}, modified_at = datetime('now'), modified_by = 'local-user' WHERE app_agent_id = #{appAgentId} AND is_del = 0")
    int updateCurrentVersion(@Param("appAgentId") Long appAgentId,
                             @Param("versionId") Long versionId,
                             @Param("agentStatus") int agentStatus);

    // ── Soft Delete ──

    @Update("""
            UPDATE agentrt_agent
            SET is_del = 1,
                agent_code = agent_code || '__deleted__' || app_agent_id,
                modified_at = datetime('now'),
                modified_by = 'local-user'
            WHERE app_agent_id = #{appAgentId}
            """)
    int softDeleteAgent(@Param("appAgentId") Long appAgentId);

    // ── Version ──

    @Insert("""
            INSERT INTO agentrt_version (
              app_agent_id, version_no, version_desc, snapshot_config, prev_version_id,
              release_note, status, published_at, published_by, created_by, modified_by
            ) VALUES (
              #{appAgentId}, #{versionNo}, #{versionDesc}, #{snapshotConfig}, #{prevVersionId},
              #{releaseNote}, #{status}, #{publishedAt}, #{publishedBy}, #{createdBy}, #{modifiedBy}
            )
            """)
    @Options(useGeneratedKeys = true, keyProperty = "versionId", keyColumn = "version_id")
    int insertVersion(Map<String, Object> payload);

    @Update("UPDATE agentrt_version SET status = 0, modified_at = datetime('now'), modified_by = 'local-user' WHERE app_agent_id = #{appAgentId} AND status = 1 AND is_del = 0")
    int demoteVersion(@Param("appAgentId") Long appAgentId);

    @Select("SELECT COUNT(*) FROM agentrt_version WHERE app_agent_id = #{appAgentId} AND is_del = 0")
    int countVersions(@Param("appAgentId") Long appAgentId);

    // ── Binding Soft Deletes ──

    @Update("UPDATE agentrt_skill SET is_del = 1, modified_at = datetime('now'), modified_by = 'local-user' WHERE app_agent_id = #{appAgentId} AND is_del = 0")
    int softDeleteSkillBindings(@Param("appAgentId") Long appAgentId);

    @Update("UPDATE agentrt_tool SET is_del = 1, modified_at = datetime('now'), modified_by = 'local-user' WHERE app_agent_id = #{appAgentId} AND is_del = 0")
    int softDeleteToolBindings(@Param("appAgentId") Long appAgentId);

    @Update("UPDATE agentrt_mcp SET is_del = 1, modified_at = datetime('now'), modified_by = 'local-user' WHERE app_agent_id = #{appAgentId} AND is_del = 0")
    int softDeleteMcpBindings(@Param("appAgentId") Long appAgentId);

    @Update("UPDATE agentrt_a2ui_template SET is_del = 1, modified_at = datetime('now'), modified_by = 'local-user' WHERE app_agent_id = #{appAgentId} AND is_del = 0")
    int softDeleteA2uiBindings(@Param("appAgentId") Long appAgentId);

    // ── Binding Selects ──

    @Select("""
            SELECT b.app_agent_skill_id AS bindingId,
                   b.skill_id,
                   b.config AS bindConfig,
                   s.skill_name,
                   s.skill_code,
                   s.skill_desc,
                   s.skill_type,
                   s.skill_status
            FROM agentrt_skill b
            LEFT JOIN agentcc_skill s ON b.skill_id = s.skill_id AND s.is_del = 0
            WHERE b.app_agent_id = #{appAgentId} AND b.is_del = 0
            """)
    List<Map<String, Object>> selectBoundSkills(@Param("appAgentId") Long appAgentId);

    @Select("""
            SELECT b.app_agent_tool_id AS bindingId,
                   b.tool_id,
                   b.priority,
                   b.is_required,
                   b.config AS bindConfig,
                   t.tool_name,
                   t.tool_code,
                   t.tool_desc,
                   t.tool_type,
                   t.tool_status,
                   t.icon_config
            FROM agentrt_tool b
            LEFT JOIN agentcc_tool t ON b.tool_id = t.tool_id AND t.is_del = 0
            WHERE b.app_agent_id = #{appAgentId} AND b.is_del = 0
            """)
    List<Map<String, Object>> selectBoundTools(@Param("appAgentId") Long appAgentId);

    @Select("""
            SELECT b.app_agent_mcp_service_id AS bindingId,
                   b.mcp_service_id,
                   b.config AS bindConfig,
                   b.is_enabled,
                   m.service_name,
                   m.service_code,
                   m.service_desc,
                   m.service_type,
                   m.service_status
            FROM agentrt_mcp b
            LEFT JOIN agentcc_mcp_service m ON b.mcp_service_id = m.mcp_service_id AND m.is_del = 0
            WHERE b.app_agent_id = #{appAgentId} AND b.is_del = 0
            """)
    List<Map<String, Object>> selectBoundMcp(@Param("appAgentId") Long appAgentId);

    @Select("""
            SELECT b.agentrt_a2ui_template_id AS bindingId,
                   b.template_id,
                   b.bind_status,
                   b.config AS bindConfig,
                   t.template_name,
                   t.surface_id,
                   t.template_desc,
                   t.category,
                   t.template_status,
                   t.icon_config
            FROM agentrt_a2ui_template b
            LEFT JOIN agentcc_a2ui_template t ON b.template_id = t.template_id AND t.is_del = 0
            WHERE b.app_agent_id = #{appAgentId} AND b.is_del = 0
            """)
    List<Map<String, Object>> selectBoundA2ui(@Param("appAgentId") Long appAgentId);

    // ── Active agents for session options ──

    @Select("""
            SELECT app_agent_id, agent_name, agent_code, agent_status
            FROM agentrt_agent
            WHERE is_del = 0 AND agent_status = 1
            ORDER BY agent_name
            """)
    List<Map<String, Object>> selectActiveAppAgents();
}
