package com.winning.ihs.agentrt.rag.spi;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 解析统一产物 —— 借鉴 DoclingDocument + RAG-Anything content_list + MinerU middle.json。
 *
 * <p>ParsedArtifact 是对齐阶段新增的增强产物，不替代现有 ParsedDocument。
 * ParsedDocument.content 仍是入库 Markdown。</p>
 */
public record ParsedArtifact(
    String docId,
    String fileName,
    String mimeType,
    String parserName,
    String parserVersion,
    String fileHash,
    int pageCount,

    String parsedMarkdownPath,
    String blocksPath,
    String contentListPath,
    String qualityReportPath,
    String assetsDir,
    String rawJsonPath,

    List<DocumentBlock> blocks,
    QualityReport qualityReport,

    ArtifactStatus status,
    String errorMessage,
    Instant parsedAt
) {

    public enum ArtifactStatus { SUCCESS, PARTIAL, FAILED }

    public String markdown() {
        if (blocks == null || blocks.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (DocumentBlock b : blocks) {
            if (b.quality() == DocumentBlock.BlockQuality.REJECTED) continue;
            String md = b.markdown();
            if (md != null && !md.isEmpty()) sb.append(md).append("\n\n");
        }
        return sb.toString().trim();
    }

    public ParsedDocument toLegacyDocument() {
        String content = markdown();
        return new ParsedDocument(
            fileName,
            content,
            Map.of("parser", parserName, "pageCount", String.valueOf(pageCount)),
            "origin:" + fileName
        );
    }

    public static ParsedArtifact failed(String fileName, String mimeType, String parserName,
                                         String parserVersion, String errorMessage) {
        return new ParsedArtifact(
            null, fileName, mimeType, parserName, parserVersion, null, 0,
            null, null, null, null, null, null,
            List.of(), null,
            ArtifactStatus.FAILED, errorMessage, Instant.now()
        );
    }

    public static ParsedArtifact success(String fileName, String mimeType, String parserName,
                                          String parserVersion, int pageCount,
                                          String markdown, List<DocumentBlock> blocks) {
        return new ParsedArtifact(
            java.util.UUID.randomUUID().toString(), fileName, mimeType, parserName, parserVersion,
            null, pageCount,
            null, null, null, null, null, null,
            blocks, null,
            ArtifactStatus.SUCCESS, null, Instant.now()
        );
    }
}
