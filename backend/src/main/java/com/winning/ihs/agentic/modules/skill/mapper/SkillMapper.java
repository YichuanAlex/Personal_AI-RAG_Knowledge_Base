package com.winning.ihs.agentic.modules.skill.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.winning.ihs.agentic.modules.skill.entity.SkillEntity;
import org.apache.ibatis.annotations.*;

import java.util.List;
import java.util.Map;

@Mapper
public interface SkillMapper extends BaseMapper<SkillEntity> {

    // ---- Skill CRUD ----

    @Select("""
            <script>
            SELECT * FROM agentcc_skill WHERE is_del = 0
            <if test="keyword != null and keyword != ''">
              AND (LOWER(skill_name) LIKE LOWER('%' || #{keyword} || '%')
                   OR LOWER(skill_code) LIKE LOWER('%' || #{keyword} || '%')
                   OR LOWER(skill_desc) LIKE LOWER('%' || #{keyword} || '%'))
            </if>
            <if test="skillStatus != null">
              AND skill_status = #{skillStatus}
            </if>
            <choose>
              <when test="resourceScope == 'EXCLUSIVE'">
                AND owner_user_id = #{currentUserId}
              </when>
              <when test="resourceScope == 'USER_VISIBLE'">
                AND (owner_user_id = #{currentUserId} OR resource_scope = 'PUBLIC')
              </when>
              <otherwise>
                <!-- ALL: no scope filter -->
              </otherwise>
            </choose>
            ORDER BY created_at DESC
            LIMIT #{size} OFFSET #{offset}
            </script>
            """)
    List<Map<String, Object>> selectSkills(
            @Param("keyword") String keyword,
            @Param("skillStatus") Integer skillStatus,
            @Param("resourceScope") String resourceScope,
            @Param("currentUserId") String currentUserId,
            @Param("size") int size,
            @Param("offset") int offset);

    @Select("""
            <script>
            SELECT COUNT(*) FROM agentcc_skill WHERE is_del = 0
            <if test="keyword != null and keyword != ''">
              AND (LOWER(skill_name) LIKE LOWER('%' || #{keyword} || '%')
                   OR LOWER(skill_code) LIKE LOWER('%' || #{keyword} || '%')
                   OR LOWER(skill_desc) LIKE LOWER('%' || #{keyword} || '%'))
            </if>
            <if test="skillStatus != null">
              AND skill_status = #{skillStatus}
            </if>
            <choose>
              <when test="resourceScope == 'EXCLUSIVE'">
                AND owner_user_id = #{currentUserId}
              </when>
              <when test="resourceScope == 'USER_VISIBLE'">
                AND (owner_user_id = #{currentUserId} OR resource_scope = 'PUBLIC')
              </when>
              <otherwise>
                <!-- ALL: no scope filter -->
              </otherwise>
            </choose>
            </script>
            """)
    int countSkills(
            @Param("keyword") String keyword,
            @Param("skillStatus") Integer skillStatus,
            @Param("resourceScope") String resourceScope,
            @Param("currentUserId") String currentUserId);

    @Select("SELECT * FROM agentcc_skill WHERE skill_id = #{skillId} AND is_del = 0")
    Map<String, Object> selectSkillById(@Param("skillId") Long skillId);

    @Select("""
            SELECT skill_id, skill_name, skill_code, skill_status, resource_scope
            FROM agentcc_skill
            WHERE skill_id = #{skillId} AND is_del = 0
            """)
    Map<String, Object> selectSkillForBinding(@Param("skillId") Long skillId);

    @Select("""
            <script>
            SELECT * FROM agentcc_skill WHERE skill_code = #{skillCode} AND is_del = 0
            <if test="excludeId != null">
              AND skill_id != #{excludeId}
            </if>
            </script>
            """)
    Map<String, Object> selectSkillByCode(
            @Param("skillCode") String skillCode,
            @Param("excludeId") Long excludeId);

    @Insert("""
            INSERT INTO agentcc_skill (
              skill_name, skill_code, skill_desc, skill_type, skill_status,
              trigger_mode, package_path, package_hash, call_count, version_no,
              config, resource_scope, owner_user_id, owner_app_agent_id, owner_avatar_instance_id,
              is_del, created_at, created_by, modified_at, modified_by
            ) VALUES (
              #{skillName}, #{skillCode}, #{skillDesc}, #{skillType}, #{skillStatus},
              #{triggerMode}, #{packagePath}, #{packageHash}, #{callCount}, #{versionNo},
              #{config}, #{resourceScope}, #{ownerUserId}, #{ownerAppAgentId}, #{ownerAvatarInstanceId},
              0, datetime('now'), 'local-user', datetime('now'), 'local-user'
            )
            """)
    @Options(useGeneratedKeys = true, keyProperty = "skillId", keyColumn = "skill_id")
    int insertSkill(SkillEntity skill);

    @Update("""
            UPDATE agentcc_skill
            SET is_del = 0,
                skill_name = #{skillName},
                skill_code = #{skillCode},
                skill_desc = #{skillDesc},
                skill_type = #{skillType},
                skill_status = #{skillStatus},
                trigger_mode = #{triggerMode},
                package_path = #{packagePath},
                package_hash = #{packageHash},
                version_no = #{versionNo},
                config = #{config},
                resource_scope = #{resourceScope},
                owner_user_id = #{ownerUserId},
                owner_app_agent_id = #{ownerAppAgentId},
                owner_avatar_instance_id = #{ownerAvatarInstanceId},
                modified_at = datetime('now'),
                modified_by = 'local-user'
            WHERE skill_id = #{skillId} AND is_del = 1
            """)
    int restoreSkill(SkillEntity skill);

    @Update("""
            <script>
            UPDATE agentcc_skill
            SET
              skill_name = #{skillName},
              skill_code = #{skillCode},
              skill_desc = #{skillDesc},
              skill_type = #{skillType},
              trigger_mode = #{triggerMode},
              package_path = #{packagePath},
              package_hash = #{packageHash},
              version_no = #{versionNo},
              config = #{config},
              resource_scope = #{resourceScope},
              owner_user_id = #{ownerUserId},
              owner_app_agent_id = #{ownerAppAgentId},
              owner_avatar_instance_id = #{ownerAvatarInstanceId},
              modified_at = datetime('now'),
              modified_by = 'local-user'
            WHERE skill_id = #{skillId} AND is_del = 0
            </script>
            """)
    int updateSkill(SkillEntity skill);

    @Update("""
            UPDATE agentcc_skill
            SET skill_status = #{status},
                modified_at = datetime('now')
            WHERE skill_id = #{skillId} AND is_del = 0
            """)
    int updateSkillStatus(@Param("skillId") Long skillId, @Param("status") Integer status);

    @Update("""
            UPDATE agentcc_skill
            SET is_del = 1,
                modified_at = datetime('now')
            WHERE skill_id = #{skillId}
            """)
    int softDeleteSkill(@Param("skillId") Long skillId);

    // ---- Binding counts ----

    @Select("SELECT COUNT(*) FROM agentrt_skill WHERE skill_id = #{skillId} AND is_del = 0")
    int countAppAgentBindings(@Param("skillId") Long skillId);

    @Select("SELECT COUNT(*) FROM agentrt_avatar_instance_skill WHERE skill_id = #{skillId} AND is_del = 0")
    int countAvatarBindings(@Param("skillId") Long skillId);

    // ---- Binding names (limit 5) ----

    @Select("""
            SELECT a.app_agent_name
            FROM agentrt_skill b
            INNER JOIN agentrt_app_agent a ON b.app_agent_id = a.app_agent_id
            WHERE b.skill_id = #{skillId} AND b.is_del = 0 AND a.is_del = 0
            ORDER BY a.created_at DESC
            LIMIT 5
            """)
    List<Map<String, Object>> selectBoundAppAgentNames(@Param("skillId") Long skillId);

    @Select("""
            SELECT v.avatar_instance_name
            FROM agentrt_avatar_instance_skill b
            INNER JOIN agentrt_avatar_instance v ON b.avatar_instance_id = v.avatar_instance_id
            WHERE b.skill_id = #{skillId} AND b.is_del = 0 AND v.is_del = 0
            ORDER BY b.bound_at DESC
            LIMIT 5
            """)
    List<Map<String, Object>> selectBoundAvatarNames(@Param("skillId") Long skillId);

    // ---- Binding list queries ----

    @Select("""
            SELECT s.*, b.app_agent_skill_id, b.app_agent_id, b.config AS bind_config
            FROM agentrt_skill b
            INNER JOIN agentcc_skill s ON b.skill_id = s.skill_id
            WHERE b.app_agent_id = #{appAgentId} AND b.is_del = 0 AND s.is_del = 0
            ORDER BY s.created_at DESC
            """)
    List<Map<String, Object>> selectAppAgentSkills(@Param("appAgentId") Long appAgentId);

    @Select("""
            SELECT s.*, b.instance_skill_id, b.avatar_instance_id, b.is_enabled, b.config AS bind_config, b.bound_at
            FROM agentrt_avatar_instance_skill b
            INNER JOIN agentcc_skill s ON b.skill_id = s.skill_id
            WHERE b.avatar_instance_id = #{avatarInstanceId} AND b.is_del = 0 AND s.is_del = 0
            ORDER BY b.bound_at DESC
            """)
    List<Map<String, Object>> selectAvatarInstanceSkills(@Param("avatarInstanceId") Long avatarInstanceId);

    // ---- Binding duplicate check ----

    @Select("SELECT COUNT(*) FROM agentrt_skill WHERE app_agent_id = #{appAgentId} AND skill_id = #{skillId} AND is_del = 0")
    int countAppAgentSkillBinding(@Param("appAgentId") Long appAgentId, @Param("skillId") Long skillId);

    @Select("SELECT COUNT(*) FROM agentrt_avatar_instance_skill WHERE avatar_instance_id = #{avatarInstanceId} AND skill_id = #{skillId} AND is_del = 0")
    int countAvatarSkillBinding(@Param("avatarInstanceId") Long avatarInstanceId, @Param("skillId") Long skillId);

    // ---- Binding insert ----

    @Insert("""
            INSERT INTO agentrt_skill (
              app_agent_id, skill_id, config, is_del,
              created_at, created_by, modified_at, modified_by
            ) VALUES (
              #{appAgentId}, #{skillId}, #{config}, 0,
              datetime('now'), 'local-user', datetime('now'), 'local-user'
            )
            """)
    @Options(useGeneratedKeys = true, keyProperty = "appAgentSkillId", keyColumn = "app_agent_skill_id")
    int insertAppAgentBinding(
            @Param("appAgentId") Long appAgentId,
            @Param("skillId") Long skillId,
            @Param("config") String config);

    @Insert("""
            INSERT INTO agentrt_avatar_instance_skill (
              avatar_instance_id, skill_id, is_enabled, config, bound_at, is_del,
              created_at, created_by, modified_at, modified_by
            ) VALUES (
              #{avatarInstanceId}, #{skillId}, #{isEnabled}, #{config}, datetime('now'), 0,
              datetime('now'), 'local-user', datetime('now'), 'local-user'
            )
            """)
    @Options(useGeneratedKeys = true, keyProperty = "instanceSkillId", keyColumn = "instance_skill_id")
    int insertAvatarBinding(
            @Param("avatarInstanceId") Long avatarInstanceId,
            @Param("skillId") Long skillId,
            @Param("isEnabled") Integer isEnabled,
            @Param("config") String config);

    // ---- Binding soft-delete (individual) ----

    @Update("""
            UPDATE agentrt_skill
            SET is_del = 1, modified_at = datetime('now')
            WHERE app_agent_id = #{appAgentId} AND skill_id = #{skillId} AND is_del = 0
            """)
    int softDeleteAppAgentBinding(@Param("appAgentId") Long appAgentId, @Param("skillId") Long skillId);

    @Update("""
            UPDATE agentrt_avatar_instance_skill
            SET is_del = 1, modified_at = datetime('now')
            WHERE avatar_instance_id = #{avatarInstanceId} AND skill_id = #{skillId} AND is_del = 0
            """)
    int softDeleteAvatarBinding(@Param("avatarInstanceId") Long avatarInstanceId, @Param("skillId") Long skillId);

    // ---- Binding soft-delete (bulk by skillId) ----

    @Update("""
            UPDATE agentrt_skill
            SET is_del = 1, modified_at = datetime('now')
            WHERE skill_id = #{skillId} AND is_del = 0
            """)
    int softDeleteAppAgentBindingsBySkillId(@Param("skillId") Long skillId);

    @Update("""
            UPDATE agentrt_avatar_instance_skill
            SET is_del = 1, modified_at = datetime('now')
            WHERE skill_id = #{skillId} AND is_del = 0
            """)
    int softDeleteAvatarBindingsBySkillId(@Param("skillId") Long skillId);

    // ---- Binding toggle ----

    @Update("""
            UPDATE agentrt_avatar_instance_skill
            SET is_enabled = #{isEnabled}, modified_at = datetime('now')
            WHERE avatar_instance_id = #{avatarInstanceId} AND skill_id = #{skillId} AND is_del = 0
            """)
    int updateAvatarBindingEnabled(
            @Param("avatarInstanceId") Long avatarInstanceId,
            @Param("skillId") Long skillId,
            @Param("isEnabled") Integer isEnabled);
}
