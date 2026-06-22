package com.winning.ihs.agentic.modules.a2ui.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("agentrt_avatar_instance_a2ui_template")
public class AvatarA2uiBindingEntity {

    @com.baomidou.mybatisplus.annotation.TableId(type = IdType.AUTO)
    private Integer avatarInstanceA2uiTemplateId;

    private String avatarInstanceId;

    private Integer templateId;

    private Integer versionId;

    private Integer isEnabled;

    private String config;

    private String boundAt;

    @TableLogic
    private Integer isDel;

    private String createdBy;

    private String createdAt;

    private String modifiedBy;

    private String modifiedAt;
}
