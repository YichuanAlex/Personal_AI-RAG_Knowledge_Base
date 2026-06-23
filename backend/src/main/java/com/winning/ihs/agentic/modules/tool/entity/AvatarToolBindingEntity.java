package com.winning.ihs.agentic.modules.tool.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("agentrt_avatar_instance_tool")
public class AvatarToolBindingEntity {

    @com.baomidou.mybatisplus.annotation.TableId(type = IdType.AUTO)
    private Integer instanceToolId;

    private Integer avatarInstanceId;
    private Integer toolId;
    private Integer isEnabled;
    private String config;
    private String boundAt;

    @TableLogic
    private Integer isDel;

    private String createdAt;
    private String createdBy;
    private String modifiedAt;
    private String modifiedBy;
}
