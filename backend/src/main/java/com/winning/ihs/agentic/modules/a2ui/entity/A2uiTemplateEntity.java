package com.winning.ihs.agentic.modules.a2ui.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("agentcc_a2ui_template")
public class A2uiTemplateEntity {

    @com.baomidou.mybatisplus.annotation.TableId(type = IdType.AUTO)
    private Integer templateId;

    private String surfaceId;

    private String templateName;

    private String templateDesc;

    private String category;

    private String tags;

    private String scenarios;

    private Integer riskLevel;

    private String visibilityScopes;

    private Integer templateStatus;

    private Integer currentVersionId;

    private Integer actionCount;

    private String iconConfig;

    private Integer sortOrder;

    private String operationRemark;

    private Integer callCount;

    private String lastCalledAt;

    private String resourceScope;

    private String ownerUserId;

    private String ownerAppAgentId;

    private String ownerAvatarInstanceId;

    @TableLogic
    private Integer isDel;

    private String createdAt;

    private String createdBy;

    private String modifiedAt;

    private String modifiedBy;
}
