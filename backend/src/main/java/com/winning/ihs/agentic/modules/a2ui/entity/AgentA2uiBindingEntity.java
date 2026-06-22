package com.winning.ihs.agentic.modules.a2ui.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("agentrt_a2ui_template")
public class AgentA2uiBindingEntity {

    @com.baomidou.mybatisplus.annotation.TableId(type = IdType.AUTO)
    private Integer agentrtA2uiTemplateId;

    private String appAgentId;

    private Integer templateId;

    private Integer bindStatus;

    private String config;

    @TableLogic
    private Integer isDel;

    private String createdBy;

    private String createdAt;

    private String modifiedBy;

    private String modifiedAt;
}
