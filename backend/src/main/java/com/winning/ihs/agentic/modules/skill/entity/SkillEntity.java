package com.winning.ihs.agentic.modules.skill.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("agentcc_skill")
public class SkillEntity {
    @TableId(type = IdType.AUTO)
    private Long skillId;
    private String skillName;
    private String skillCode;
    private String skillDesc;
    private Integer skillType;
    private Integer skillStatus; // 0=DRAFT, 1=PUBLISHED, 3=DISABLED
    private String triggerMode; // JSON
    private String packagePath;
    private String packageHash;
    private Integer callCount;
    private String versionNo;
    private String config; // JSON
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
