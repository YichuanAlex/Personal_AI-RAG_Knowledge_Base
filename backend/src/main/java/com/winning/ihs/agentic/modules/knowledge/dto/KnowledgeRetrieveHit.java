package com.winning.ihs.agentic.modules.knowledge.dto;

import lombok.Data;

@Data
public class KnowledgeRetrieveHit {
    private String id;
    private String docId;
    private String content;
    private double score;
    private String sourceUri;
    private String collection;
}
