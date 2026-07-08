package com.winning.ihs.agentrt.rag.spi;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * 入库前质量门禁。
 *
 * <p>对 ParsedArtifact 中的所有 block 做规则判定，
 * 输出过滤后的 clean markdown 和带 quality 标记的 block 列表。
 *
 * <p>借鉴 RAGFlow 乱码检测 3 策略 + MinerU discarded_blocks 机制。</p>
 */
public interface QualityGate {

    /**
     * 对解析产物执行质量检查，返回带 quality 标记的 ParsedArtifact。
     *
     * @param artifact 原始解析产物
     * @return 新 ParsedArtifact，含 qualityReport + 带 quality 标记的 blocks
     */
    ParsedArtifact inspect(ParsedArtifact artifact);

    /**
     * 对纯文本内容做质量检查，生成单块 ParsedArtifact 并走 inspect。
     * 覆盖 ReaderRegistry / raw content 等非 ParserEngine 路径。
     *
     * @param text       原始文本内容
     * @param docId      文档标识
     * @param parserName 解析器名称
     * @param mimeType   媒体类型
     * @return 带 qualityReport 的 ParsedArtifact
     */
    default ParsedArtifact inspectContent(String text, String docId, String parserName, String mimeType) {
        if (text == null || text.isBlank()) {
            return ParsedArtifact.failed("unknown", mimeType, parserName, "0", "empty_content");
        }
        DocumentBlock block = new DocumentBlock(
                "content-0", DocumentBlock.BlockType.TEXT, 0, 0,
                text, text, null, null, null, null,
                Map.of("source", "raw_text"), DocumentBlock.BlockQuality.ACCEPTED
        );
        ParsedArtifact synthetic = new ParsedArtifact(
                docId, "unknown", mimeType, parserName, "1.0", null, 0,
                null, null, null, null, null, null,
                List.of(block), null,
                ParsedArtifact.ArtifactStatus.SUCCESS, null, Instant.now()
        );
        return inspect(synthetic);
    }
}
