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
    private LastRunView lastRun;
    private String origin;
}
