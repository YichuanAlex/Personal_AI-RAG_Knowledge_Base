package com.winning.ihs.agentic.modules.memory.dto;

import lombok.Data;

@Data
public class MemoryListRequest {
    private String directory;
    private String userId;
    private String keyword;
    /** 页签 id：all / identity / preference / practice / portrait / journal / lesson */
    private String tab;
    private String duration;
    private String mount;
    private String status;
    private Integer page;
    private Integer size;
}
