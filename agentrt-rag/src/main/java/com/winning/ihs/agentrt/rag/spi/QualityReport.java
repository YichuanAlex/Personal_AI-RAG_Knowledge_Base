package com.winning.ihs.agentrt.rag.spi;

import java.util.List;

/**
 * 解析质量报告 — 借鉴 MinerU discarded_blocks + RAGFlow 乱码检测 + Docling status。
 */
public record QualityReport(
    String docId,
    String parserName,
    String status,
    double qualityScore,
    QualitySummary summary,
    List<QualityIssue> issues,
    GateResult gate
) {

    public record QualitySummary(
        int pageCount,
        int blockCount,
        int acceptedBlockCount,
        int degradedBlockCount,
        int rejectedBlockCount,
        int tableCount,
        int imageCount,
        boolean ocrUsed
    ) {}

    public record QualityIssue(
        String stage,
        String severity,
        String code,
        String message,
        Integer page,
        String blockId
    ) {}

    public record GateResult(
        boolean indexable,
        String reason
    ) {}
}
