package com.winning.ihs.agentic.modules.knowledge.dto;

import lombok.Data;

@Data
public class KnowledgeListRequest {
    private String directory;
    private String keyword;
    private String collection;
    private Integer page = 1;
    private Integer size = 20;
}
