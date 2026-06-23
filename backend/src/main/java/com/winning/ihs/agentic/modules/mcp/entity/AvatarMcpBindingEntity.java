package com.winning.ihs.agentic.modules.mcp.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("agentrt_avatar_instance_mcp_service")
public class AvatarMcpBindingEntity {

    @com.baomidou.mybatisplus.annotation.TableId(type = IdType.AUTO)
    private Integer avatarInstanceMcpServiceId;

    private String avatarInstanceId;
    private Integer mcpServiceId;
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
