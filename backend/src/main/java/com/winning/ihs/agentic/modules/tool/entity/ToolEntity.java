package com.winning.ihs.agentic.modules.tool.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("agentcc_tool")
public class ToolEntity {

    @com.baomidou.mybatisplus.annotation.TableId(type = IdType.AUTO)
    private Long toolId;

    private String toolName;
    private String toolCode;
    private String toolDesc;
    private Integer toolType;
    private Integer toolStatus;
    private Integer accessType;
    private String iconConfig;
    private String inputSchema;
    private String outputSchema;
    private String versionNo;
    private String config;
    private Integer callCount;
    private Integer avgLatency;
    private String resourceScope;
    private String ownerUserId;
    private Long ownerAppAgentId;
    private Long ownerAvatarInstanceId;

    @TableLogic
    private Integer isDel;

    private String createdAt;
    private String createdBy;
    private String modifiedAt;
    private String modifiedBy;
}
