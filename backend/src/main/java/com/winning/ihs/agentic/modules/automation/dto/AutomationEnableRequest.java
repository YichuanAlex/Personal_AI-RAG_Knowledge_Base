package com.winning.ihs.agentic.modules.automation.dto;

import lombok.Data;

@Data
public class AutomationEnableRequest {
    private String jobKey;
    private String directory;
    private boolean enabled;
}
