package com.winning.ihs.agentic.modules.automation.dto;

import lombok.Data;

@Data
public class AutomationRunView {
    private String todoId;
    private String sessionId;
    private String status;
    private String triggerMode;
    private Long fireAt;
    private Long startedAt;
    private Long finishedAt;
    private String summary;
    private String errorMessage;
}
