package com.winning.ihs.agentic.modules.automation.dto;

import lombok.Data;

@Data
public class AutomationTodosRequest {
    private String jobKey;
    private Integer limit;
}
