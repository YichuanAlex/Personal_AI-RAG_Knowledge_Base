package com.winning.ihs.agentic.modules.automation.dto;

import lombok.Data;

@Data
public class AutomationUpsertRequest {
    private String directory;
    private String name;
    private String displayName;
    private String agent;
    private String prompt;
    private String scheduleMode;
    private String cronExpr;
    private String intervalExpr;
    private Long onceAtMs;
    private java.util.Map<String, Object> scheduleUi;
    private Boolean enabled;
}
