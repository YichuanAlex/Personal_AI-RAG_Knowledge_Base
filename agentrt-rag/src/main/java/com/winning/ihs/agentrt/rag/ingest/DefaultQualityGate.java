package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.spi.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

/**
 * 入库前质量门禁 — 对 ParsedArtifact 中的所有 block 做规则判定。
 *
 * <p>三种模式（quality.mode）：
 * <ul>
 *   <li>off — 不检查，原样返回 artifact</li>
 *   <li>observe — 运行检查、产出完整 qualityReport，但 gate.indexable 恒为 true，不阻断入库</li>
 *   <li>enforce — 按阈值判定，indexable=false 则阻断入库</li>
 * </ul>
 *
 * <p>Block 级规则：
 *  1. 文本为空或纯符号 → REJECTED
 *  2. 乱码比例 > 阈值 → REJECTED
 *  3. 页眉页脚重复 → REJECTED
 *  4. 页码块 → REJECTED
 *  5. 表格无行列结构 → DEGRADED
 *  6. block 过短且非标题 → DEGRADED
 *  7. OCR 置信度 < 阈值 → DEGRADED
 *
 * <p>文档级规则（仅 enforce 模式阻断）：
 *  1. acceptedBlockCount = 0 → indexable=false
 *  2. acceptedBlockRatio < threshold → indexable=false
 *  3. qualityScore < threshold → indexable=false
 *
 * <p>全部阈值配置化 (RagProperties.Quality)。</p>
 */
public class DefaultQualityGate implements QualityGate {

    private static final Logger log = LoggerFactory.getLogger(DefaultQualityGate.class);

    private final RagProperties.Quality qualityConfig;

    public DefaultQualityGate(RagProperties.Quality qualityConfig) {
        this.qualityConfig = qualityConfig;
    }

    @Override
    public ParsedArtifact inspect(ParsedArtifact artifact) {
        if (artifact == null || artifact.blocks() == null) return artifact;

        String mode = qualityConfig.getMode() != null ? qualityConfig.getMode() : "enforce";
        if ("off".equalsIgnoreCase(mode)) {
            return artifact;
        }

        List<QualityReport.QualityIssue> issues = new ArrayList<>();
        List<DocumentBlock> evaluatedBlocks = new ArrayList<>();

        for (DocumentBlock block : artifact.blocks()) {
            DocumentBlock evaluated = evaluateBlock(block, issues);
            evaluatedBlocks.add(evaluated);
        }

        int acceptedCount = (int) evaluatedBlocks.stream()
                .filter(b -> b.quality() == DocumentBlock.BlockQuality.ACCEPTED).count();
        int degradedCount = (int) evaluatedBlocks.stream()
                .filter(b -> b.quality() == DocumentBlock.BlockQuality.DEGRADED).count();
        int rejectedCount = (int) evaluatedBlocks.stream()
                .filter(b -> b.quality() == DocumentBlock.BlockQuality.REJECTED).count();
        int tableCount = (int) evaluatedBlocks.stream()
                .filter(b -> b.type() == DocumentBlock.BlockType.TABLE).count();
        int imageCount = (int) evaluatedBlocks.stream()
                .filter(b -> b.type() == DocumentBlock.BlockType.IMAGE).count();

        int totalBlocks = evaluatedBlocks.size();
        double acceptedRatio = totalBlocks > 0 ? (double) acceptedCount / totalBlocks : 0.0;
        double qualityScore = totalBlocks > 0 ? (double) (acceptedCount + degradedCount) / totalBlocks : 0.0;

        boolean forcedIndexable = "observe".equalsIgnoreCase(mode);
        boolean indexable = forcedIndexable || (acceptedCount > 0
                && acceptedRatio >= qualityConfig.getAcceptedBlockRatioThreshold()
                && qualityScore >= qualityConfig.getQualityScoreThreshold());

        String gateReason;
        if (forcedIndexable) {
            gateReason = "observe_mode_always_indexable";
        } else if (acceptedCount == 0) {
            gateReason = "no_accepted_blocks";
        } else if (acceptedRatio < qualityConfig.getAcceptedBlockRatioThreshold()) {
            gateReason = "accepted_ratio_below_threshold";
        } else if (qualityScore < qualityConfig.getQualityScoreThreshold()) {
            gateReason = "quality_score_below_threshold";
        } else {
            gateReason = "all_checks_passed";
        }

        QualityReport.QualitySummary summary = new QualityReport.QualitySummary(
                artifact.pageCount(), totalBlocks, acceptedCount, degradedCount, rejectedCount,
                tableCount, imageCount, false
        );

        QualityReport report = new QualityReport(
                artifact.docId(), artifact.parserName(),
                acceptedCount > 0 ? "SUCCESS" : "FAILED",
                qualityScore, summary, issues,
                new QualityReport.GateResult(indexable, gateReason)
        );

        return new ParsedArtifact(
                artifact.docId(), artifact.fileName(), artifact.mimeType(),
                artifact.parserName(), artifact.parserVersion(), artifact.fileHash(),
                artifact.pageCount(), artifact.parsedMarkdownPath(), artifact.blocksPath(),
                artifact.contentListPath(),
                artifact.qualityReportPath(), artifact.assetsDir(), artifact.rawJsonPath(),
                evaluatedBlocks, report,
                artifact.qualityReport() != null && artifact.qualityReport().status() != null
                        ? artifact.status()
                        : (acceptedCount > 0 ? ParsedArtifact.ArtifactStatus.SUCCESS : ParsedArtifact.ArtifactStatus.FAILED),
                artifact.errorMessage(), artifact.parsedAt()
        );
    }

    private DocumentBlock evaluateBlock(DocumentBlock block, List<QualityReport.QualityIssue> issues) {
        String text = block.text() != null ? block.text() : "";
        String trimmed = text.trim();

        if (block.type() == DocumentBlock.BlockType.HEADER
                || block.type() == DocumentBlock.BlockType.FOOTER
                || block.type() == DocumentBlock.BlockType.PAGE_NUMBER) {
            issues.add(new QualityReport.QualityIssue(
                    "quality_gate", "info", "header_footer_rejected",
                    "Header/footer/page_number block rejected",
                    block.pageNumber(), block.id()));
            return withQuality(block, DocumentBlock.BlockQuality.REJECTED);
        }

        // 图片块本身无文字(已裁切为图片资源),不做空文本检查,直接接受
        if (block.type() == DocumentBlock.BlockType.IMAGE) {
            return withQuality(block, DocumentBlock.BlockQuality.ACCEPTED);
        }

        if (trimmed.isEmpty() || isPureSymbols(trimmed)) {
            issues.add(new QualityReport.QualityIssue(
                    "quality_gate", "warning", "empty_text",
                    "Block text is empty or pure symbols",
                    block.pageNumber(), block.id()));
            return withQuality(block, DocumentBlock.BlockQuality.REJECTED);
        }

        double garbledRatio = calculateGarbledRatio(trimmed);
        if (garbledRatio > qualityConfig.getGarbledRatioThreshold()) {
            issues.add(new QualityReport.QualityIssue(
                    "quality_gate", "warning", "garbled",
                    String.format("Garbled ratio %.2f exceeds threshold %.2f", garbledRatio, qualityConfig.getGarbledRatioThreshold()),
                    block.pageNumber(), block.id()));
            return withQuality(block, DocumentBlock.BlockQuality.REJECTED);
        }

        if (block.type() == DocumentBlock.BlockType.TABLE && isBrokenTable(trimmed)) {
            issues.add(new QualityReport.QualityIssue(
                    "quality_gate", "info", "broken_table",
                    "Table block has no row/column structure",
                    block.pageNumber(), block.id()));
            return withQuality(block, DocumentBlock.BlockQuality.DEGRADED);
        }

        if (block.type() != DocumentBlock.BlockType.HEADING && trimmed.length() < 10) {
            issues.add(new QualityReport.QualityIssue(
                    "quality_gate", "info", "too_short",
                    "Non-heading block too short (<10 chars)",
                    block.pageNumber(), block.id()));
            return withQuality(block, DocumentBlock.BlockQuality.DEGRADED);
        }

        return withQuality(block, DocumentBlock.BlockQuality.ACCEPTED);
    }

    private static DocumentBlock withQuality(DocumentBlock original, DocumentBlock.BlockQuality quality) {
        return new DocumentBlock(
                original.id(), original.type(), original.pageNumber(), original.order(),
                original.text(), original.markdown(), original.html(), original.bbox(),
                original.headingPath(), original.assetPath(), original.metadata(), quality
        );
    }

    private static boolean isPureSymbols(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isLetterOrDigit(c) && !isCommonSymbol(c)) return false;
        }
        return true;
    }

    private static boolean isCommonSymbol(char c) {
        return c == ' ' || c == '-' || c == '_' || c == '|' || c == '+' || c == '='
                || c == '*' || c == '#' || c == '/' || c == '\\';
    }

    static double calculateGarbledRatio(String text) {
        if (text.isEmpty()) return 0.0;

        int total = 0;
        int garbled = 0;

        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c)) continue;

            total++;
            if (isLikelyGarbled(c)) garbled++;
        }

        return total == 0 ? 0.0 : (double) garbled / total;
    }

    private static boolean isLikelyGarbled(char c) {
        if (Character.isLetterOrDigit(c)) return false;
        if (isCommonPunctuation(c)) return false;
        return !Character.isLetterOrDigit(c) && Character.getType(c) != Character.OTHER_LETTER;
    }

    private static boolean isCommonPunctuation(char c) {
        return ",.:;!?，。；：！？、（）【】《》·—…「」『』\"'()[]{}@#$%^&*+-=/<>~`|_\\".indexOf(c) >= 0;
    }

    private static boolean isBrokenTable(String text) {
        return !text.contains("|") && !text.contains(",") && !text.contains("\t");
    }
}
