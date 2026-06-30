package com.winning.ihs.agentic.modules.automation.dto;

import lombok.Data;

@Data
public class AutomationYamlUpdateRequest {
    private String jobKey;
    private String displayName;
    private String prompt;
    private String scheduleMode;
    private String cronExpr;
    private String intervalExpr;
    private Long onceAtMs;
    private Boolean enabled;
}
