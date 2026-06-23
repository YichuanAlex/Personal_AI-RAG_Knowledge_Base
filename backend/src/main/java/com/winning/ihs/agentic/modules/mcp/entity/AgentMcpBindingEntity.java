package com.winning.ihs.agentic.modules.mcp.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("agentrt_mcp")
public class AgentMcpBindingEntity {

    @com.baomidou.mybatisplus.annotation.TableId(type = IdType.AUTO)
    private Integer appAgentMcpServiceId;

    private String appAgentId;
    private Integer mcpServiceId;
    private String config;
    private Integer isEnabled;

    @TableLogic
    private Integer isDel;

    private String createdAt;
    private String createdBy;
    private String modifiedAt;
    private String modifiedBy;
}
