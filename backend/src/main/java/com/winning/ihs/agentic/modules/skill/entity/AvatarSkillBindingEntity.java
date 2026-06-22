package com.winning.ihs.agentic.modules.skill.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("agentrt_avatar_instance_skill")
public class AvatarSkillBindingEntity {
    @TableId(type = IdType.AUTO)
    private Long instanceSkillId;
    private Long avatarInstanceId;
    private Long skillId;
    private Integer isEnabled;
    private String config; // JSON
    private String boundAt;
    @TableLogic
    private Integer isDel;
    private String createdAt;
    private String createdBy;
    private String modifiedAt;
    private String modifiedBy;
}
