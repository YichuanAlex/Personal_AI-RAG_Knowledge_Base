package com.winning.ihs.agentic.modules.automation.dto;

import lombok.Data;

@Data
public class AutomationView {
    private String jobKey;
    private String name;
    private String displayName;
    private String agent;
    private String prompt;
    private String scope;
    /** 物料库 scope 展示标签，如 testbot / 公共 / 用户 admin */
    private String scopeLabel;
    /** 物料库内相对路径，如 dgspace/agents/testbot/.agent/jobs/foo.job.yaml */
    private String yamlPath;
    private String scheduleLabel;
    private String triggerType;
    private String triggerExpr;
    private java.util.Map<String, Object> scheduleUi;
    private boolean enabled;
    private long createdAt;
    private long updatedAt;
    private long nextFireAt;
    private int runCount;
    /** 单次计划时间（毫秒），nextFireAt 消费后仍保留 */
    private Long onceAtMs;
    /** job 绑定的前端工作空间（spec.params.workspace 或 dialog params） */
    private String workspaceDirectory;
    private LastRunView lastRun;
    private String origin;
}
