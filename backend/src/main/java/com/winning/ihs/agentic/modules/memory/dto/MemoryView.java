package com.winning.ihs.agentic.modules.memory.dto;

import lombok.Data;

@Data
public class MemoryView {
    private String id;
    private String memoryType;
    private String typeLabel;
    private String duration;
    private String durationLabel;
    private String mount;
    private String mountLabel;
    private String workspaceScope;
    private String content;
    private String summary;
    private String status;
    private double confidence;
    private String origin;
    private String sourceHint;
    private long createdAt;
    private long updatedAt;
    private String portraitChapter;
}
