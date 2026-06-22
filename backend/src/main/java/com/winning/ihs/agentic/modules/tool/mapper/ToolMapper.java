package com.winning.ihs.agentic.modules.tool.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.winning.ihs.agentic.modules.tool.entity.ToolEntity;
import org.apache.ibatis.annotations.*;

import java.util.List;
import java.util.Map;

public interface ToolMapper extends BaseMapper<ToolEntity> {

    // ── Query ──

    @Select("""
            <script>
            SELECT * FROM agentcc_tool WHERE is_del = 0
            <if test="keyword != null and keyword != ''">
                AND (LOWER(tool_name) LIKE LOWER('%' || #{keyword} || '%')
                     OR LOWER(tool_code) LIKE LOWER('%' || #{keyword} || '%'))
            </if>
            <if test="toolType != null">
                AND tool_type = #{toolType}
            </if>
            <if test="statusFilter != null">
                AND tool_status = #{statusFilter}
            </if>
            <if test="accessType != null and accessType != ''">
                AND access_type = #{accessType}
            </if>
            <if test="excludeMcp != null and excludeMcp == true">
                AND tool_type != 2
            </if>
            <if test="resourceScope != null and resourceScope != ''">
                AND resource_scope = #{resourceScope}
            </if>
            ORDER BY created_at DESC
            LIMIT #{size} OFFSET #{offset}
            </script>
            """)
    List<Map<String, Object>> selectTools(
            @Param("keyword") String keyword,
            @Param("toolType") Integer toolType,
            @Param("statusFilter") Integer statusFilter,
            @Param("accessType") String accessType,
            @Param("excludeMcp") Boolean excludeMcp,
            @Param("resourceScope") String resourceScope,
            @Param("size") int size,
            @Param("offset") int offset);

    @Select("""
            <script>
            SELECT COUNT(*) FROM agentcc_tool WHERE is_del = 0
            <if test="keyword != null and keyword != ''">
                AND (LOWER(tool_name) LIKE LOWER('%' || #{keyword} || '%')
                     OR LOWER(tool_code) LIKE LOWER('%' || #{keyword} || '%'))
            </if>
            <if test="toolType != null">
                AND tool_type = #{toolType}
            </if>
            <if test="statusFilter != null">
                AND tool_status = #{statusFilter}
            </if>
            <if test="accessType != null and accessType != ''">
                AND access_type = #{accessType}
            </if>
            <if test="excludeMcp != null and excludeMcp == true">
                AND tool_type != 2
            </if>
            <if test="resourceScope != null and resourceScope != ''">
                AND resource_scope = #{resourceScope}
            </if>
            </script>
            """)
    int countTools(
            @Param("keyword") String keyword,
            @Param("toolType") Integer toolType,
            @Param("statusFilter") Integer statusFilter,
            @Param("accessType") String accessType,
            @Param("excludeMcp") Boolean excludeMcp,
            @Param("resourceScope") String resourceScope);

    @Select("""
            SELECT tool_id, tool_name, tool_code, tool_desc, tool_type, tool_status,
                   access_type, icon_config, input_schema, output_schema,
                   version_no, config, call_count, avg_latency,
                   resource_scope, owner_user_id, owner_app_agent_id, owner_avatar_instance_id,
                   created_at, created_by, modified_at, modified_by
            FROM agentcc_tool
            WHERE tool_id = #{toolId} AND is_del = 0
            """)
    Map<String, Object> selectToolById(@Param("toolId") Long toolId);

    @Select("""
            SELECT tool_id, tool_name, tool_code, tool_type, tool_status, access_type,
                   resource_scope, config
            FROM agentcc_tool
            WHERE tool_id = #{toolId} AND is_del = 0
            """)
    Map<String, Object> selectToolForBinding(@Param("toolId") Long toolId);

    @Select("""
            <script>
            SELECT * FROM agentcc_tool WHERE tool_code = #{toolCode} AND is_del = 0
            <if test="excludeId != null">
                AND tool_id != #{excludeId}
            </if>
            </script>
            """)
    Map<String, Object> selectToolByCode(
            @Param("toolCode") String toolCode,
            @Param("excludeId") Long excludeId);

    // ── Insert / Restore ──

    @Insert("""
            INSERT INTO agentcc_tool (
                tool_name, tool_code, tool_desc, tool_type, tool_status,
                access_type, icon_config, input_schema, output_schema,
                version_no, config, call_count, avg_latency,
                resource_scope, owner_user_id, owner_app_agent_id, owner_avatar_instance_id,
                is_del, created_at, created_by, modified_at, modified_by
            ) VALUES (
                #{toolName}, #{toolCode}, #{toolDesc}, #{toolType}, #{toolStatus},
                #{accessType}, #{iconConfig}, #{inputSchema}, #{outputSchema},
                #{versionNo}, #{config}, 0, 0,
                #{resourceScope}, #{ownerUserId}, #{ownerAppAgentId}, #{ownerAvatarInstanceId},
                0, datetime('now'), 'local-user', datetime('now'), 'local-user'
            )
            """)
    @Options(useGeneratedKeys = true, keyProperty = "toolId", keyColumn = "tool_id")
    int insertTool(ToolEntity tool);

    @Update("""
            UPDATE agentcc_tool
            SET is_del = 0, modified_at = datetime('now'), modified_by = 'local-user'
            WHERE tool_id = #{toolId} AND is_del = 1
            """)
    int restoreTool(@Param("toolId") Long toolId);

    // ── Update ──

    @Update("""
            <script>
            UPDATE agentcc_tool
            SET
                tool_name = #{toolName},
                tool_desc = #{toolDesc},
                tool_type = #{toolType},
                access_type = #{accessType},
                icon_config = #{iconConfig},
                input_schema = #{inputSchema},
                output_schema = #{outputSchema},
                version_no = #{versionNo},
                config = #{config},
                resource_scope = #{resourceScope},
                modified_at = datetime('now'),
                modified_by = 'local-user'
            WHERE tool_id = #{toolId} AND is_del = 0
            </script>
            """)
    int updateTool(ToolEntity tool);

    @Update("""
            UPDATE agentcc_tool
            SET tool_status = #{status}, modified_at = datetime('now'), modified_by = 'local-user'
            WHERE tool_id = #{toolId} AND is_del = 0
            """)
    int updateToolStatus(
            @Param("toolId") Long toolId,
            @Param("status") Integer status);

    @Update("""
            UPDATE agentcc_tool
            SET is_del = 1, modified_at = datetime('now'), modified_by = 'local-user'
            WHERE tool_id = #{toolId}
            """)
    int softDeleteTool(@Param("toolId") Long toolId);

    // ── Binding counts ──

    @Select("SELECT COUNT(*) FROM agentrt_tool WHERE tool_id = #{toolId} AND is_del = 0")
    int countAppAgentBindings(@Param("toolId") Long toolId);

    @Select("SELECT COUNT(*) FROM agentrt_avatar_instance_tool WHERE tool_id = #{toolId} AND is_del = 0")
    int countAvatarBindings(@Param("toolId") Long toolId);

    @Select("""
            SELECT a.app_agent_name
            FROM agentrt_tool b
            INNER JOIN agentcc_app_agent a ON b.app_agent_id = a.app_agent_id
            WHERE b.tool_id = #{toolId} AND b.is_del = 0 AND a.is_del = 0
            """)
    List<Map<String, Object>> selectBoundAppAgentNames(@Param("toolId") Long toolId);

    @Select("""
            SELECT v.avatar_instance_name
            FROM agentrt_avatar_instance_tool b
            INNER JOIN agentcc_avatar_instance v ON b.avatar_instance_id = v.avatar_instance_id
            WHERE b.tool_id = #{toolId} AND b.is_del = 0 AND v.is_del = 0
            """)
    List<Map<String, Object>> selectBoundAvatarNames(@Param("toolId") Long toolId);

    // ── Duplicate check ──

    @Select("SELECT COUNT(*) FROM agentrt_tool WHERE app_agent_id = #{appAgentId} AND tool_id = #{toolId} AND is_del = 0")
    int countAppAgentToolBinding(
            @Param("appAgentId") Long appAgentId,
            @Param("toolId") Long toolId);

    @Select("SELECT COUNT(*) FROM agentrt_avatar_instance_tool WHERE avatar_instance_id = #{avatarInstanceId} AND tool_id = #{toolId} AND is_del = 0")
    int countAvatarToolBinding(
            @Param("avatarInstanceId") Long avatarInstanceId,
            @Param("toolId") Long toolId);

    // ── Insert bindings ──

    @Insert("""
            INSERT INTO agentrt_tool (
                app_agent_id, tool_id, priority, is_required, config,
                is_del, created_at, created_by, modified_at, modified_by
            ) VALUES (
                #{appAgentId}, #{toolId}, #{priority}, #{isRequired}, #{config},
                0, datetime('now'), 'local-user', datetime('now'), 'local-user'
            )
            """)
    @Options(useGeneratedKeys = true, keyProperty = "appAgentToolId", keyColumn = "app_agent_tool_id")
    int insertAppAgentBinding(
            @Param("appAgentId") Long appAgentId,
            @Param("toolId") Long toolId,
            @Param("priority") Integer priority,
            @Param("isRequired") Integer isRequired,
            @Param("config") String config);

    @Insert("""
            INSERT INTO agentrt_avatar_instance_tool (
                avatar_instance_id, tool_id, is_enabled, config, bound_at,
                is_del, created_at, created_by, modified_at, modified_by
            ) VALUES (
                #{avatarInstanceId}, #{toolId}, #{isEnabled}, #{config}, datetime('now'),
                0, datetime('now'), 'local-user', datetime('now'), 'local-user'
            )
            """)
    @Options(useGeneratedKeys = true, keyProperty = "instanceToolId", keyColumn = "instance_tool_id")
    int insertAvatarBinding(
            @Param("avatarInstanceId") Long avatarInstanceId,
            @Param("toolId") Long toolId,
            @Param("isEnabled") Integer isEnabled,
            @Param("config") String config);

    // ── Soft-delete single binding ──

    @Update("""
            UPDATE agentrt_tool
            SET is_del = 1, modified_at = datetime('now'), modified_by = 'local-user'
            WHERE app_agent_id = #{appAgentId} AND tool_id = #{toolId} AND is_del = 0
            """)
    int softDeleteAppAgentBinding(
            @Param("appAgentId") Long appAgentId,
            @Param("toolId") Long toolId);

    @Update("""
            UPDATE agentrt_avatar_instance_tool
            SET is_del = 1, modified_at = datetime('now'), modified_by = 'local-user'
            WHERE avatar_instance_id = #{avatarInstanceId} AND tool_id = #{toolId} AND is_del = 0
            """)
    int softDeleteAvatarBinding(
            @Param("avatarInstanceId") Long avatarInstanceId,
            @Param("toolId") Long toolId);

    // ── Soft-delete all bindings for a tool ──

    @Update("""
            UPDATE agentrt_tool
            SET is_del = 1, modified_at = datetime('now'), modified_by = 'local-user'
            WHERE tool_id = #{toolId} AND is_del = 0
            """)
    int softDeleteAppAgentBindingsByToolId(@Param("toolId") Long toolId);

    @Update("""
            UPDATE agentrt_avatar_instance_tool
            SET is_del = 1, modified_at = datetime('now'), modified_by = 'local-user'
            WHERE tool_id = #{toolId} AND is_del = 0
            """)
    int softDeleteAvatarBindingsByToolId(@Param("toolId") Long toolId);

    // ── Enable / disable avatar binding ──

    @Update("""
            UPDATE agentrt_avatar_instance_tool
            SET is_enabled = #{isEnabled}, modified_at = datetime('now'), modified_by = 'local-user'
            WHERE avatar_instance_id = #{avatarInstanceId} AND tool_id = #{toolId} AND is_del = 0
            """)
    int updateAvatarBindingEnabled(
            @Param("avatarInstanceId") Long avatarInstanceId,
            @Param("toolId") Long toolId,
            @Param("isEnabled") Integer isEnabled);

    // ── Binding list queries ──

    @Select("""
            SELECT t.*, b.app_agent_tool_id, b.app_agent_id, b.priority, b.is_required, b.config AS bind_config
            FROM agentrt_tool b
            INNER JOIN agentcc_tool t ON b.tool_id = t.tool_id
            WHERE b.app_agent_id = #{appAgentId} AND b.is_del = 0 AND t.is_del = 0
            ORDER BY b.priority ASC
            """)
    List<Map<String, Object>> selectAppAgentTools(@Param("appAgentId") Long appAgentId);

    @Select("""
            SELECT t.*, b.instance_tool_id, b.avatar_instance_id, b.is_enabled, b.config AS bind_config, b.bound_at
            FROM agentrt_avatar_instance_tool b
            INNER JOIN agentcc_tool t ON b.tool_id = t.tool_id
            WHERE b.avatar_instance_id = #{avatarInstanceId} AND b.is_del = 0 AND t.is_del = 0
            ORDER BY b.bound_at DESC
            """)
    List<Map<String, Object>> selectAvatarInstanceTools(@Param("avatarInstanceId") Long avatarInstanceId);
}
