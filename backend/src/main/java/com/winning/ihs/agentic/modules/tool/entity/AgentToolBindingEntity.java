package com.winning.ihs.agentic.modules.tool.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("agentrt_tool")
public class AgentToolBindingEntity {

    @com.baomidou.mybatisplus.annotation.TableId(type = IdType.AUTO)
    private Integer appAgentToolId;

    private Integer appAgentId;
    private Integer toolId;
    private Integer priority;
    private Integer isRequired;
    private String config;

    @TableLogic
    private Integer isDel;

    private String createdAt;
    private String createdBy;
    private String modifiedAt;
    private String modifiedBy;
}
