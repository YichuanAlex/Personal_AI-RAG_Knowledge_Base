package com.winning.ihs.agentic.modules.a2ui.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("agentcc_a2ui_template_version")
public class A2uiTemplateVersionEntity {

    @com.baomidou.mybatisplus.annotation.TableId(type = IdType.AUTO)
    private Integer versionId;

    private Integer templateId;

    private String versionNo;

    private String fileName;

    private Integer fileSize;

    private String fileHash;

    private String storageKey;

    private String validationStatus;

    private String validationMessage;

    private String failureReason;

    private String parsedSurfaceId;

    private String catalogDescription;

    private String catalogKeywords;

    private String catalogStage;

    private String catalogStatusCode;

    private String catalogMode;

    private String componentSummary;

    private String contextParams;

    private String loadEvents;

    private String actionEvents;

    private String rawJson;

    private String versionNote;

    private Integer isCurrent;

    @TableLogic
    private Integer isDel;

    private String createdAt;

    private String createdBy;
}
