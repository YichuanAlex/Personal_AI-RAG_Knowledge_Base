package com.winning.ihs.agentic.modules.knowledge.dto;

import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
public class KnowledgeSummaryView {
    private String directory;
    private int totalDocCount;
    private int totalChunkCount;
    private int collectionCount;
    private List<String> collections;
    private Map<String, Integer> docCountByCollection;
}
