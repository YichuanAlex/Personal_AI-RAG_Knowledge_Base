package com.winning.ihs.agentic.modules.automation.dto;

import lombok.Data;

@Data
public class LastRunView {
    private String status;
    private Long finishedAt;
    private String summary;
}
