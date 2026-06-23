package com.winning.ihs.agentic.modules.a2ui.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.winning.ihs.agentic.modules.a2ui.entity.A2uiTemplateEntity;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

/**
 * A2UI template mapper — SQLite-adapted, annotation-based.
 * Extends BaseMapper for MyBatis-Plus insert/updateById support.
 * Custom queries use @Select/@Update with SQLite-compatible SQL.
 */
public interface A2uiMapper extends BaseMapper<A2uiTemplateEntity> {

    // ── Template queries ──

    @Select("""
            <script>
            SELECT * FROM agentcc_a2ui_template
            WHERE is_del = 0
            <if test="keyword != null and keyword != ''">
                AND template_name LIKE '%' || #{keyword} || '%'
            </if>
            <if test="templateStatus != null">
                AND template_status = #{templateStatus}
            </if>
            <if test="riskLevel != null">
                AND risk_level = #{riskLevel}
            </if>
            <if test="visibilityScope != null and visibilityScope != ''">
                AND json_extract(visibility_scopes, '$.scope') = #{visibilityScope}
            </if>
            <if test="resourceScope != null and resourceScope != ''">
                AND resource_scope = #{resourceScope}
            </if>
            <if test="category != null and category != ''">
                AND category = #{category}
            </if>
            ORDER BY sort_order ASC, created_at DESC
            LIMIT #{size} OFFSET #{offset}
            </script>
            """)
    List<Map<String, Object>> selectTemplates(@Param("keyword") String keyword,
                                               @Param("templateStatus") Integer templateStatus,
                                               @Param("riskLevel") Integer riskLevel,
                                               @Param("visibilityScope") String visibilityScope,
                                               @Param("resourceScope") String resourceScope,
                                               @Param("category") String category,
                                               @Param("size") int size,
                                               @Param("offset") int offset);

    @Select("""
            <script>
            SELECT COUNT(*) FROM agentcc_a2ui_template
            WHERE is_del = 0
            <if test="keyword != null and keyword != ''">
                AND template_name LIKE '%' || #{keyword} || '%'
            </if>
            <if test="templateStatus != null">
                AND template_status = #{templateStatus}
            </if>
            <if test="riskLevel != null">
                AND risk_level = #{riskLevel}
            </if>
            <if test="visibilityScope != null and visibilityScope != ''">
                AND json_extract(visibility_scopes, '$.scope') = #{visibilityScope}
            </if>
            <if test="resourceScope != null and resourceScope != ''">
                AND resource_scope = #{resourceScope}
            </if>
            <if test="category != null and category != ''">
                AND category = #{category}
            </if>
            </script>
            """)
    int countTemplates(@Param("keyword") String keyword,
                       @Param("templateStatus") Integer templateStatus,
                       @Param("riskLevel") Integer riskLevel,
                       @Param("visibilityScope") String visibilityScope,
                       @Param("resourceScope") String resourceScope,
                       @Param("category") String category);

    @Select("""
            SELECT * FROM agentcc_a2ui_template
            WHERE template_id = #{templateId} AND is_del = 0
            """)
    Map<String, Object> selectTemplateById(@Param("templateId") Integer templateId);

    @Select("""
            <script>
            SELECT * FROM agentcc_a2ui_template
            WHERE template_name = #{templateName} AND is_del = 0
            <if test="excludeId != null">
                AND template_id != #{excludeId}
            </if>
            </script>
            """)
    Map<String, Object> selectTemplateByName(@Param("templateName") String templateName,
                                              @Param("excludeId") Integer excludeId);

    @Update("""
            UPDATE agentcc_a2ui_template
            SET template_status = #{status}, modified_at = datetime('now'), modified_by = 'local-user'
            WHERE template_id = #{templateId} AND is_del = 0
            """)
    int updateTemplateStatus(@Param("templateId") Integer templateId,
                             @Param("status") Integer status);

    @Update("""
            UPDATE agentcc_a2ui_template
            SET is_del = 1, template_status = 4, modified_at = datetime('now'), modified_by = 'local-user'
            WHERE template_id = #{templateId} AND is_del = 0
            """)
    int softDeleteTemplate(@Param("templateId") Integer templateId);

    @Update("""
            UPDATE agentcc_a2ui_template
            SET current_version_id = #{versionId},
                component_summary = #{componentSummary},
                context_params = #{contextParams},
                load_events = #{loadEvents},
                action_events = #{actionEvents},
                modified_at = datetime('now'), modified_by = 'local-user'
            WHERE template_id = #{templateId} AND is_del = 0
            """)
    int promoteCurrentVersion(@Param("templateId") Integer templateId,
                              @Param("versionId") Integer versionId,
                              @Param("componentSummary") String componentSummary,
                              @Param("contextParams") String contextParams,
                              @Param("loadEvents") String loadEvents,
                              @Param("actionEvents") String actionEvents);

    @Update("""
            UPDATE agentcc_a2ui_template
            SET current_version_id = #{versionId}, modified_at = datetime('now'), modified_by = 'local-user'
            WHERE template_id = #{templateId} AND is_del = 0
            """)
    int updateTemplateCurrentVersion(@Param("templateId") Integer templateId,
                                     @Param("versionId") Integer versionId);

    // ── App-agent binding queries ──

    @Update("""
            UPDATE agentrt_a2ui_template
            SET is_del = 1, modified_at = datetime('now'), modified_by = 'local-user'
            WHERE template_id = #{templateId} AND is_del = 0
            """)
    int softDeleteAppAgentBindingsByTemplateId(@Param("templateId") Integer templateId);

    @Select("""
            SELECT COUNT(*) FROM agentrt_a2ui_template
            WHERE template_id = #{templateId} AND is_del = 0
            """)
    int countAppAgentBindings(@Param("templateId") Integer templateId);

    @Select("""
            SELECT a.agent_name, a.agent_code
            FROM agentrt_a2ui_template b
            INNER JOIN agentrt_agent a ON b.app_agent_id = a.app_agent_id
            WHERE b.template_id = #{templateId} AND b.is_del = 0 AND a.is_del = 0
            """)
    List<Map<String, Object>> selectBoundAppAgentNames(@Param("templateId") Integer templateId);

    @Select("""
            SELECT COUNT(*) FROM agentrt_a2ui_template
            WHERE app_agent_id = #{appAgentId} AND template_id = #{templateId} AND is_del = 0
            """)
    int countAppAgentBinding(@Param("appAgentId") Integer appAgentId,
                             @Param("templateId") Integer templateId);

    // ── Avatar instance binding queries ──

    @Update("""
            UPDATE agentrt_avatar_instance_a2ui_template
            SET is_del = 1, modified_at = datetime('now'), modified_by = 'local-user'
            WHERE template_id = #{templateId} AND is_del = 0
            """)
    int softDeleteAvatarBindingsByTemplateId(@Param("templateId") Integer templateId);

    @Select("""
            SELECT COUNT(*) FROM agentrt_avatar_instance_a2ui_template
            WHERE template_id = #{templateId} AND is_del = 0
            """)
    int countAvatarBindings(@Param("templateId") Integer templateId);

    @Select("""
            SELECT v.instance_name, v.avatar_code
            FROM agentrt_avatar_instance_a2ui_template b
            INNER JOIN agentrt_avatar_instance v ON b.avatar_instance_id = v.avatar_instance_id
            WHERE b.template_id = #{templateId} AND b.is_del = 0 AND v.is_del = 0
            """)
    List<Map<String, Object>> selectBoundAvatarNames(@Param("templateId") Integer templateId);

    @Select("""
            SELECT COUNT(*) FROM agentrt_avatar_instance_a2ui_template
            WHERE avatar_instance_id = #{avatarInstanceId} AND template_id = #{templateId} AND is_del = 0
            """)
    int countAvatarBinding(@Param("avatarInstanceId") Integer avatarInstanceId,
                           @Param("templateId") Integer templateId);

    @Select("""
            SELECT t.*, b.agentrt_a2ui_template_id, b.app_agent_id, b.bind_status, b.config AS bind_config
            FROM agentrt_a2ui_template b
            INNER JOIN agentcc_a2ui_template t ON b.template_id = t.template_id
            WHERE b.app_agent_id = #{appAgentId} AND b.is_del = 0 AND t.is_del = 0
            ORDER BY t.sort_order ASC
            """)
    List<Map<String, Object>> selectAppAgentBindings(@Param("appAgentId") Integer appAgentId);

    @Select("""
            SELECT t.*, b.avatar_instance_a2ui_template_id, b.avatar_instance_id, b.version_id,
                   b.is_enabled, b.config AS bind_config, b.bound_at
            FROM agentrt_avatar_instance_a2ui_template b
            INNER JOIN agentcc_a2ui_template t ON b.template_id = t.template_id
            WHERE b.avatar_instance_id = #{avatarInstanceId} AND b.is_del = 0 AND t.is_del = 0
            ORDER BY b.bound_at DESC
            """)
    List<Map<String, Object>> selectAvatarBindings(@Param("avatarInstanceId") Integer avatarInstanceId);

    // ── Version queries ──

    @Select("""
            SELECT * FROM agentcc_a2ui_template_version
            WHERE template_id = #{templateId} AND is_del = 0
            ORDER BY version_no DESC
            """)
    List<Map<String, Object>> selectVersions(@Param("templateId") Integer templateId);

    @Select("""
            SELECT * FROM agentcc_a2ui_template_version
            WHERE version_id = #{versionId} AND is_del = 0
            """)
    Map<String, Object> selectVersionById(@Param("versionId") Integer versionId);

    @Select("""
            SELECT * FROM agentcc_a2ui_template_version
            WHERE template_id = #{templateId} AND is_current = 1 AND is_del = 0
            """)
    Map<String, Object> selectCurrentVersion(@Param("templateId") Integer templateId);

    @Update("""
            UPDATE agentcc_a2ui_template_version
            SET is_current = 0
            WHERE template_id = #{templateId} AND is_current = 1 AND is_del = 0
            """)
    int clearCurrentVersions(@Param("templateId") Integer templateId);

    @Update("""
            UPDATE agentcc_a2ui_template_version
            SET is_current = #{isCurrent}
            WHERE version_id = #{versionId} AND is_del = 0
            """)
    int updateVersionIsCurrent(@Param("versionId") Integer versionId,
                               @Param("isCurrent") Integer isCurrent);

    @Update("""
            UPDATE agentcc_a2ui_template_version
            SET is_del = 1
            WHERE template_id = #{templateId} AND is_del = 0
            """)
    int softDeleteTemplateVersions(@Param("templateId") Integer templateId);
}
