package com.winning.ihs.agentic.modules.skill.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("agentrt_skill")
public class AgentSkillBindingEntity {
    @TableId(type = IdType.AUTO)
    private Long appAgentSkillId;
    private Long appAgentId;
    private Long skillId;
    private String config; // JSON
    @TableLogic
    private Integer isDel;
    private String createdAt;
    private String createdBy;
    private String modifiedAt;
    private String modifiedBy;
}
