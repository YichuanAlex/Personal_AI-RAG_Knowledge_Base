package com.winning.ihs.agentic.modules.avatar.mapper;

import org.apache.ibatis.annotations.*;

import java.util.List;
import java.util.Map;

@Mapper
public interface AvatarMapper {

    // ── List & Count ──

    @Select("""
            <script>
            SELECT ai.avatar_instance_id, ai.avatar_code, ai.instance_name, ai.instance_desc,
                   ai.icon_letter, ai.icon_config, ai.icon_url, ai.icon_file_key,
                   ai.user_id, ai.system_prompt, ai.model_id, ai.max_tokens, ai.temperature,
                   ai.instance_status, ai.total_sessions, ai.today_sessions, ai.active_sessions,
                   ai.memory_count, ai.workspace_size, ai.custom_config,
                   json_extract(ai.custom_config, '$.scene') AS scene,
                   json_extract(ai.custom_config, '$.publishStatus') AS publishStatus,
                   ai.scheduled_cleanup_at,
                   ai.created_at, ai.created_by, ai.modified_at, ai.modified_by,
                   (SELECT COUNT(*) FROM agentrt_avatar_instance_skill
                    WHERE avatar_instance_id = ai.avatar_instance_id AND is_del = 0) AS skill_count,
                   (SELECT COUNT(*) FROM agentrt_avatar_instance_tool
                    WHERE avatar_instance_id = ai.avatar_instance_id AND is_del = 0) AS tool_count,
                   (SELECT COUNT(*) FROM agentrt_avatar_instance_mcp_service
                    WHERE avatar_instance_id = ai.avatar_instance_id AND is_del = 0) AS mcp_count,
                   (SELECT COUNT(*) FROM agentrt_avatar_instance_a2ui_template
                    WHERE avatar_instance_id = ai.avatar_instance_id AND is_del = 0) AS a2ui_count
            FROM agentrt_avatar_instance ai
            WHERE ai.is_del = 0
            <if test="keyword != null and keyword != ''">
              AND (ai.instance_name LIKE '%' || #{keyword} || '%'
                   OR ai.avatar_code LIKE '%' || #{keyword} || '%')
            </if>
            <if test="instanceStatus != null">
              AND ai.instance_status = #{instanceStatus}
            </if>
            <if test="scene != null and scene != ''">
              AND json_extract(ai.custom_config, '$.scene') = #{scene}
            </if>
            <if test="publishStatus != null and publishStatus != ''">
              AND json_extract(ai.custom_config, '$.publishStatus') = #{publishStatus}
            </if>
            ORDER BY ai.modified_at DESC
            LIMIT #{size} OFFSET #{offset}
            </script>
            """)
    List<Map<String, Object>> selectInstances(@Param("keyword") String keyword,
                                               @Param("scene") String scene,
                                               @Param("publishStatus") String publishStatus,
                                               @Param("instanceStatus") Integer instanceStatus,
                                               @Param("size") int size,
                                               @Param("offset") int offset);

    @Select("""
            <script>
            SELECT COUNT(*) FROM agentrt_avatar_instance ai
            WHERE ai.is_del = 0
            <if test="keyword != null and keyword != ''">
              AND (ai.instance_name LIKE '%' || #{keyword} || '%'
                   OR ai.avatar_code LIKE '%' || #{keyword} || '%')
            </if>
            <if test="instanceStatus != null">
              AND ai.instance_status = #{instanceStatus}
            </if>
            <if test="scene != null and scene != ''">
              AND json_extract(ai.custom_config, '$.scene') = #{scene}
            </if>
            <if test="publishStatus != null and publishStatus != ''">
              AND json_extract(ai.custom_config, '$.publishStatus') = #{publishStatus}
            </if>
            </script>
            """)
    int countInstances(@Param("keyword") String keyword,
                       @Param("scene") String scene,
                       @Param("publishStatus") String publishStatus,
                       @Param("instanceStatus") Integer instanceStatus);

    // ── Single Instance ──

    @Select("""
            SELECT ai.*,
                   json_extract(ai.custom_config, '$.scene') AS scene,
                   json_extract(ai.custom_config, '$.publishStatus') AS publishStatus,
                   (SELECT COUNT(*) FROM agentrt_avatar_instance_skill
                    WHERE avatar_instance_id = ai.avatar_instance_id AND is_del = 0) AS skill_count,
                   (SELECT COUNT(*) FROM agentrt_avatar_instance_tool
                    WHERE avatar_instance_id = ai.avatar_instance_id AND is_del = 0) AS tool_count,
                   (SELECT COUNT(*) FROM agentrt_avatar_instance_mcp_service
                    WHERE avatar_instance_id = ai.avatar_instance_id AND is_del = 0) AS mcp_count,
                   (SELECT COUNT(*) FROM agentrt_avatar_instance_a2ui_template
                    WHERE avatar_instance_id = ai.avatar_instance_id AND is_del = 0) AS a2ui_count
            FROM agentrt_avatar_instance ai
            WHERE ai.avatar_instance_id = #{avatarInstanceId} AND ai.is_del = 0
            """)
    Map<String, Object> selectInstanceById(@Param("avatarInstanceId") Long avatarInstanceId);

    @Select("""
            <script>
            SELECT avatar_instance_id, avatar_code FROM agentrt_avatar_instance
            WHERE avatar_code = #{avatarCode} AND is_del = 0
            <if test="excludeId != null">
              AND avatar_instance_id != #{excludeId}
            </if>
            LIMIT 1
            </script>
            """)
    Map<String, Object> selectInstanceByCode(@Param("avatarCode") String avatarCode,
                                             @Param("excludeId") Long excludeId);

    // ── Insert ──

    @Insert("""
            INSERT INTO agentrt_avatar_instance (
              avatar_code, instance_name, instance_desc, icon_letter, icon_config, icon_url, icon_file_key,
              user_id, system_prompt, model_id, max_tokens, temperature,
              instance_status, total_sessions, today_sessions, active_sessions,
              memory_count, workspace_size, custom_config,
              scheduled_cleanup_at, is_del, created_by, modified_by
            ) VALUES (
              #{avatarCode}, #{instanceName}, #{instanceDesc},
              #{iconLetter}, #{iconConfig}, #{iconUrl}, #{iconFileKey},
              #{userId}, #{systemPrompt},
              #{modelId}, #{maxTokens}, #{temperature},
              #{instanceStatus}, #{totalSessions}, #{todaySessions}, #{activeSessions},
              #{memoryCount}, #{workspaceSize}, #{customConfig},
              #{scheduledCleanupAt}, 0, #{createdBy}, #{modifiedBy}
            )
            """)
    @Options(useGeneratedKeys = true, keyProperty = "avatarInstanceId", keyColumn = "avatar_instance_id")
    int insertInstance(Map<String, Object> payload);

    // ── Update ──

    @Update("""
            <script>
            UPDATE agentrt_avatar_instance
            <set>
              <if test="avatarCode != null">avatar_code = #{avatarCode},</if>
              <if test="instanceName != null">instance_name = #{instanceName},</if>
              <if test="instanceDesc != null">instance_desc = #{instanceDesc},</if>
              <if test="iconLetter != null">icon_letter = #{iconLetter},</if>
              <if test="iconConfig != null">icon_config = #{iconConfig},</if>
              <if test="iconUrl != null">icon_url = #{iconUrl},</if>
              <if test="iconFileKey != null">icon_file_key = #{iconFileKey},</if>
              <if test="userId != null">user_id = #{userId},</if>
              <if test="systemPrompt != null">system_prompt = #{systemPrompt},</if>
              <if test="modelId != null">model_id = #{modelId},</if>
              <if test="maxTokens != null">max_tokens = #{maxTokens},</if>
              <if test="temperature != null">temperature = #{temperature},</if>
              <if test="instanceStatus != null">instance_status = #{instanceStatus},</if>
              <if test="totalSessions != null">total_sessions = #{totalSessions},</if>
              <if test="todaySessions != null">today_sessions = #{todaySessions},</if>
              <if test="activeSessions != null">active_sessions = #{activeSessions},</if>
              <if test="memoryCount != null">memory_count = #{memoryCount},</if>
              <if test="workspaceSize != null">workspace_size = #{workspaceSize},</if>
              <if test="customConfig != null">custom_config = #{customConfig},</if>
              <if test="scheduledCleanupAt != null">scheduled_cleanup_at = #{scheduledCleanupAt},</if>
              modified_at = datetime('now'),
              modified_by = #{modifiedBy},
            </set>
            WHERE avatar_instance_id = #{avatarInstanceId} AND is_del = 0
            </script>
            """)
    int updateInstance(Map<String, Object> payload);

    @Update("""
            UPDATE agentrt_avatar_instance
            SET instance_status = #{instanceStatus},
                modified_at = datetime('now'),
                modified_by = 'local-user'
            WHERE avatar_instance_id = #{avatarInstanceId} AND is_del = 0
            """)
    int updateInstanceStatus(@Param("avatarInstanceId") Long avatarInstanceId,
                             @Param("instanceStatus") Integer instanceStatus);

    // ── Soft Delete ──

    @Update("""
            UPDATE agentrt_avatar_instance
            SET is_del = 1,
                scheduled_cleanup_at = datetime('now', '+30 days'),
                modified_at = datetime('now'),
                modified_by = 'local-user'
            WHERE avatar_instance_id = #{avatarInstanceId}
            """)
    int softDeleteInstance(@Param("avatarInstanceId") Long avatarInstanceId);

    // ── Config Files ──

    @Select("""
            SELECT * FROM agentrt_avatar_config_file
            WHERE avatar_instance_id = #{avatarInstanceId} AND is_del = 0
            ORDER BY file_name
            """)
    List<Map<String, Object>> selectConfigFiles(@Param("avatarInstanceId") Long avatarInstanceId);

    @Select("""
            SELECT * FROM agentrt_avatar_config_file
            WHERE avatar_instance_id = #{avatarInstanceId} AND file_name = #{fileName} AND is_del = 0
            LIMIT 1
            """)
    Map<String, Object> selectConfigFileByName(@Param("avatarInstanceId") Long avatarInstanceId,
                                                @Param("fileName") String fileName);

    @Insert("""
            INSERT INTO agentrt_avatar_config_file (
              avatar_instance_id, file_name, file_content, parsed_json, parse_status, parse_errors,
              version, is_del, created_by, modified_by
            ) VALUES (
              #{avatarInstanceId}, #{fileName}, #{fileContent},
              #{parsedJson}, #{parseStatus}, #{parseErrors},
              #{version}, 0, #{createdBy}, #{modifiedBy}
            )
            """)
    @Options(useGeneratedKeys = true, keyProperty = "avatarConfigFileId", keyColumn = "avatar_config_file_id")
    int insertConfigFile(Map<String, Object> payload);

    @Update("""
            <script>
            UPDATE agentrt_avatar_config_file
            <set>
              <if test="fileName != null">file_name = #{fileName},</if>
              <if test="fileContent != null">file_content = #{fileContent},</if>
              <if test="parsedJson != null">parsed_json = #{parsedJson},</if>
              <if test="parseStatus != null">parse_status = #{parseStatus},</if>
              <if test="parseErrors != null">parse_errors = #{parseErrors},</if>
              <if test="version != null">version = #{version},</if>
              modified_at = datetime('now'),
              modified_by = #{modifiedBy},
            </set>
            WHERE avatar_config_file_id = #{avatarConfigFileId}
            </script>
            """)
    int updateConfigFile(Map<String, Object> payload);

    // ── Config File Version ──

    @Insert("""
            INSERT INTO agentrt_avatar_config_file_version (
              avatar_config_file_id, avatar_instance_id, file_name, file_content,
              parsed_json, parse_status, parse_errors, version, change_source,
              is_del, created_by
            ) VALUES (
              #{avatarConfigFileId}, #{avatarInstanceId}, #{fileName},
              #{fileContent}, #{parsedJson}, #{parseStatus},
              #{parseErrors}, #{version}, #{changeSource},
              0, #{createdBy}
            )
            """)
    @Options(useGeneratedKeys = true, keyProperty = "avatarConfigFileVersionId", keyColumn = "avatar_config_file_version_id")
    int insertConfigFileVersion(Map<String, Object> payload);

    // ── Active Sessions ──

    @Select("""
            SELECT COUNT(*) FROM agentrt_session
            WHERE status IN (1, 2)
              AND json_extract(data, '$.avatarInstanceId') = #{avatarInstanceId}
            """)
    int countActiveSessions(@Param("avatarInstanceId") Long avatarInstanceId);

    // ── Stats helpers ──

    @Select("SELECT COUNT(*) FROM agentrt_avatar_instance WHERE is_del = 0")
    int countAll();

    @Select("SELECT COUNT(*) FROM agentrt_avatar_instance WHERE is_del = 0 AND instance_status = #{status}")
    int countByStatus(@Param("status") int status);

    // ── Active Instances ──

    @Select("""
            SELECT avatar_instance_id, avatar_code, instance_name, instance_desc,
                   icon_letter, icon_config, icon_url, icon_file_key,
                   user_id, system_prompt, model_id, max_tokens, temperature,
                   instance_status, custom_config,
                   created_at, modified_at
            FROM agentrt_avatar_instance
            WHERE is_del = 0 AND instance_status IN (1, 2, 3)
            ORDER BY instance_name
            """)
    List<Map<String, Object>> selectActiveInstances();

    // ── Templates ──

    @Select("""
            SELECT template_id, template_name, template_desc, category, surface_id,
                   icon_config, template_status, created_at, modified_at
            FROM agentcc_avatar_template
            WHERE is_del = 0
            ORDER BY template_name
            """)
    List<Map<String, Object>> selectTemplates();

    // ── Config File by ID ──

    @Select("""
            SELECT * FROM agentrt_avatar_config_file
            WHERE avatar_config_file_id = #{avatarConfigFileId}
            """)
    Map<String, Object> selectConfigFileById(@Param("avatarConfigFileId") Long avatarConfigFileId);

    // ── Hard Delete ──

    @Update("DELETE FROM agentrt_avatar_instance WHERE avatar_instance_id = #{avatarInstanceId}")
    int hardDeleteInstance(@Param("avatarInstanceId") Long avatarInstanceId);

    // ── Binding Deletes (for hard-delete cleanup) ──

    @Update("DELETE FROM agentrt_avatar_instance_skill WHERE avatar_instance_id = #{avatarInstanceId}")
    int deleteBoundSkills(@Param("avatarInstanceId") Long avatarInstanceId);

    @Update("DELETE FROM agentrt_avatar_instance_tool WHERE avatar_instance_id = #{avatarInstanceId}")
    int deleteBoundTools(@Param("avatarInstanceId") Long avatarInstanceId);

    @Update("DELETE FROM agentrt_avatar_instance_mcp_service WHERE avatar_instance_id = #{avatarInstanceId}")
    int deleteBoundMcp(@Param("avatarInstanceId") Long avatarInstanceId);

    @Update("DELETE FROM agentrt_avatar_instance_a2ui_template WHERE avatar_instance_id = #{avatarInstanceId}")
    int deleteBoundA2ui(@Param("avatarInstanceId") Long avatarInstanceId);

    @Update("DELETE FROM agentrt_avatar_config_file WHERE avatar_instance_id = #{avatarInstanceId}")
    int deleteConfigFiles(@Param("avatarInstanceId") Long avatarInstanceId);

    // ── Binding Selects ──

    @Select("""
            SELECT s.instance_skill_id AS bindingId,
                   s.avatar_instance_id, s.skill_id, s.is_enabled, s.config AS bindConfig, s.bound_at,
                   sk.skill_name, sk.skill_code, sk.skill_desc, sk.skill_type, sk.skill_status
            FROM agentrt_avatar_instance_skill s
            LEFT JOIN agentcc_skill sk ON s.skill_id = sk.skill_id AND sk.is_del = 0
            WHERE s.avatar_instance_id = #{avatarInstanceId} AND s.is_del = 0
            """)
    List<Map<String, Object>> selectBoundSkills(@Param("avatarInstanceId") Long avatarInstanceId);

    @Select("""
            SELECT t.instance_tool_id AS bindingId,
                   t.avatar_instance_id, t.tool_id, t.is_enabled, t.config AS bindConfig, t.bound_at,
                   tl.tool_name, tl.tool_code, tl.tool_desc, tl.tool_type, tl.tool_status
            FROM agentrt_avatar_instance_tool t
            LEFT JOIN agentcc_tool tl ON t.tool_id = tl.tool_id AND tl.is_del = 0
            WHERE t.avatar_instance_id = #{avatarInstanceId} AND t.is_del = 0
            """)
    List<Map<String, Object>> selectBoundTools(@Param("avatarInstanceId") Long avatarInstanceId);

    @Select("""
            SELECT m.avatar_instance_mcp_service_id AS bindingId,
                   m.avatar_instance_id, m.mcp_service_id, m.is_enabled, m.config AS bindConfig, m.bound_at,
                   ms.service_name, ms.service_code, ms.service_desc, ms.service_type, ms.service_status
            FROM agentrt_avatar_instance_mcp_service m
            LEFT JOIN agentcc_mcp_service ms ON m.mcp_service_id = ms.mcp_service_id AND ms.is_del = 0
            WHERE m.avatar_instance_id = #{avatarInstanceId} AND m.is_del = 0
            """)
    List<Map<String, Object>> selectBoundMcp(@Param("avatarInstanceId") Long avatarInstanceId);

    @Select("""
            SELECT a.avatar_instance_a2ui_template_id AS bindingId,
                   a.avatar_instance_id, a.template_id, a.version_id, a.is_enabled, a.config AS bindConfig, a.bound_at,
                   a2t.template_name, a2t.surface_id, a2t.template_desc, a2t.template_status
            FROM agentrt_avatar_instance_a2ui_template a
            LEFT JOIN agentcc_a2ui_template a2t ON a.template_id = a2t.template_id AND a2t.is_del = 0
            WHERE a.avatar_instance_id = #{avatarInstanceId} AND a.is_del = 0
            """)
    List<Map<String, Object>> selectBoundA2ui(@Param("avatarInstanceId") Long avatarInstanceId);
}
