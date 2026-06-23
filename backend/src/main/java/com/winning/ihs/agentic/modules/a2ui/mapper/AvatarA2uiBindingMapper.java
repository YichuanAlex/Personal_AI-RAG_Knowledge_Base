package com.winning.ihs.agentic.modules.a2ui.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.winning.ihs.agentic.modules.a2ui.entity.AvatarA2uiBindingEntity;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

public interface AvatarA2uiBindingMapper extends BaseMapper<AvatarA2uiBindingEntity> {

    @Select("""
            SELECT t.*, b.avatar_instance_a2ui_template_id, b.avatar_instance_id, b.version_id,
                   b.is_enabled, b.config AS bind_config, b.bound_at
            FROM agentrt_avatar_instance_a2ui_template b
            INNER JOIN agentcc_a2ui_template t ON b.template_id = t.template_id
            WHERE b.avatar_instance_id = #{avatarInstanceId} AND b.is_del = 0 AND t.is_del = 0
            ORDER BY b.bound_at DESC
            """)
    List<Map> selectAvatarInstanceA2uiTemplates(@Param("avatarInstanceId") String avatarInstanceId);

    @Select("""
            SELECT COUNT(*) FROM agentrt_avatar_instance_a2ui_template
            WHERE avatar_instance_id = #{avatarInstanceId} AND template_id = #{templateId} AND is_del = 0
            """)
    int countAvatarA2uiBinding(@Param("avatarInstanceId") String avatarInstanceId,
                               @Param("templateId") Integer templateId);

    @Update("""
            UPDATE agentrt_avatar_instance_a2ui_template
            SET is_del = 1, modified_at = datetime('now')
            WHERE avatar_instance_id = #{avatarInstanceId} AND template_id = #{templateId} AND is_del = 0
            """)
    int softDeleteAvatarBinding(@Param("avatarInstanceId") String avatarInstanceId,
                                @Param("templateId") Integer templateId);

    @Update("""
            UPDATE agentrt_avatar_instance_a2ui_template
            SET is_del = 1, modified_at = datetime('now')
            WHERE template_id = #{templateId} AND is_del = 0
            """)
    int softDeleteAvatarBindingsByTemplateId(@Param("templateId") Integer templateId);

    @Update("""
            UPDATE agentrt_avatar_instance_a2ui_template
            SET is_enabled = #{isEnabled}, modified_at = datetime('now')
            WHERE avatar_instance_id = #{avatarInstanceId} AND template_id = #{templateId} AND is_del = 0
            """)
    int updateAvatarBindingEnabled(@Param("avatarInstanceId") String avatarInstanceId,
                                   @Param("templateId") Integer templateId,
                                   @Param("isEnabled") Integer isEnabled);

    @Select("""
            SELECT COUNT(*) FROM agentrt_avatar_instance_a2ui_template
            WHERE template_id = #{templateId} AND is_del = 0
            """)
    int countAvatarBindings(@Param("templateId") Integer templateId);
}
