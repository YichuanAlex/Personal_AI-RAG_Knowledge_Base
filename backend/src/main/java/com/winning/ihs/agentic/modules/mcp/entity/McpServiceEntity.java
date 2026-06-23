package com.winning.ihs.agentic.modules.mcp.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("agentcc_mcp_service")
public class McpServiceEntity {

    @com.baomidou.mybatisplus.annotation.TableId(type = IdType.AUTO)
    private Long mcpServiceId;

    private String serviceName;
    private String serviceCode;
    private String serviceDesc;
    private Integer serviceType;
    private Integer serviceStatus;
    private String endpointUrl;
    private Integer authType;
    private String authConfig;
    private String config;
    private String syncConfig;
    private Integer connectionCount;
    private Integer toolCount;
    private Integer callCount;
    private Integer avgLatency;
    private String lastConnectedAt;
    private String lastError;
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
