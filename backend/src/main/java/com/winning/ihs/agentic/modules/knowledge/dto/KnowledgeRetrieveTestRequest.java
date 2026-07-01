package com.winning.ihs.agentic.modules.knowledge.dto;

import lombok.Data;

@Data
public class KnowledgeRetrieveTestRequest {
    private String directory;
    private String query;
    private String collection;
    private Integer topK = 5;
    private Double minScore = 0.1;
    private String mode = "hybrid";
}
