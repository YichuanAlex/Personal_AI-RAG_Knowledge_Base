package com.winning.ihs.agentic.modules.knowledge.dto;

import lombok.Data;

import java.util.List;

@Data
public class KnowledgeUploadResult {
    private String docId;
    private int chunks;
    private int embedded;
    private String format;
    private int parsedChars;
    private String status;
    private List<String> failures;

    private QualityInfo quality;

    @Data
    public static class QualityInfo {
        private double qualityScore;
        private double embeddingRatio;
        private double chineseCharRatio;
        private int avgChunkChars;
        private int maxChunkChars;
        private int shortChunks;
        private int emptyChunks;
        private List<String> warnings;
    }
}
