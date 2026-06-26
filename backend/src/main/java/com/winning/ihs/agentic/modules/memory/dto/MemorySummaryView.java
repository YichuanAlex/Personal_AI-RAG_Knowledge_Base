package com.winning.ihs.agentic.modules.memory.dto;

import lombok.Data;

@Data
public class MemorySummaryView {
    private String directory;
    private int totalMemoryCount;
    private int globalCount;
    private int workspaceCount;
    private int longTermCount;
    private int archiveCount;
    private java.util.Map<String, Integer> types;
}
