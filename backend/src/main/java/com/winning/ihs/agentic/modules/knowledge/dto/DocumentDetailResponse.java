package com.winning.ihs.agentic.modules.knowledge.dto;

import lombok.Data;
import java.util.List;

@Data
public class DocumentDetailResponse {
    private String docId;
    private String title;
    private String collection;
    private String sourceUri;
    private int chunkCount;
    private String sourceContent;
    private List<ChunkView> chunks;
    private QualityReportView qualityReport;

    @Data
    public static class ChunkView {
        private int seq;
        private String content;
        private String contextPrefix;
        private int tokenCount;
    }

    @Data
    public static class QualityReportView {
        private String docId;
        private String parserName;
        private String status;
        private double qualityScore;
        private QualitySummaryView summary;
        private List<QualityIssueView> issues;
        private GateResultView gate;
    }

    @Data
    public static class QualitySummaryView {
        private int pageCount;
        private int blockCount;
        private int acceptedBlockCount;
        private int degradedBlockCount;
        private int rejectedBlockCount;
        private int tableCount;
        private int imageCount;
        private boolean ocrUsed;
    }

    @Data
    public static class QualityIssueView {
        private String stage;
        private String severity;
        private String code;
        private String message;
        private Integer page;
        private String blockId;
    }

    @Data
    public static class GateResultView {
        private boolean indexable;
        private String reason;
    }
}
