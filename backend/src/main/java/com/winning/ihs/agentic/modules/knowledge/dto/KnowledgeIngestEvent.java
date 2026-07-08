package com.winning.ihs.agentic.modules.knowledge.dto;

import lombok.Data;

@Data
public class KnowledgeIngestEvent {
    private long seq;
    private String type;
    private String docId;
    private int page;
    private String blockType;
    private double[] bbox;
    private String markdown;
    private String html;
    private String imagePath;
    private double confidence;
    private long at;
}
