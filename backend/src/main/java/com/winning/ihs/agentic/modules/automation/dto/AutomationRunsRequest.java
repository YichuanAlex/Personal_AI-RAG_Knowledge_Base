package com.winning.ihs.agentic.modules.automation.dto;

import lombok.Data;

@Data
public class AutomationRunsRequest {
    private String jobKey;
    private Integer limit;
}
