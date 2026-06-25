package com.winning.ihs.agentic.modules.memory.dto;

import lombok.Data;

@Data
public class MemoryUpdateRequest {
    private String id;
    private String content;
    private String portraitChapter;
}
