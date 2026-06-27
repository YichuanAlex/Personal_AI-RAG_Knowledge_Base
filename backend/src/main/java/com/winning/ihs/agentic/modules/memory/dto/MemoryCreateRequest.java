package com.winning.ihs.agentic.modules.memory.dto;

import lombok.Data;

@Data
public class MemoryCreateRequest {
    private String directory;
    private String userId;
    private String memoryType;
    private String content;
    /** PROJECT_PORTRAIT 必填 */
    private String portraitChapter;
}
