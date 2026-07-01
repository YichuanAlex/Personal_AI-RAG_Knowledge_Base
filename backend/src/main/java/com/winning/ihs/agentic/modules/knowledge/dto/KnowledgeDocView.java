package com.winning.ihs.agentic.modules.knowledge.dto;

import lombok.Data;

@Data
public class KnowledgeDocView {
    private String docId;
    private String title;
    private String collection;
    private String workspaceScope;
    private String mount;
    private String mountLabel;
    private int chunkCount;
    private String sourceUri;
    private String sourceHint;
    private String summary;
    private Long createdAt;
    private Long updatedAt;
}
