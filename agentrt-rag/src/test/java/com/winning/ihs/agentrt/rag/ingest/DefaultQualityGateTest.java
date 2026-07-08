package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.spi.DocumentBlock;
import com.winning.ihs.agentrt.rag.spi.DocumentBlock.BlockQuality;
import com.winning.ihs.agentrt.rag.spi.DocumentBlock.BlockType;
import com.winning.ihs.agentrt.rag.spi.ParsedArtifact;
import com.winning.ihs.agentrt.rag.spi.QualityReport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("质量门禁 DefaultQualityGate")
class DefaultQualityGateTest {

    private DefaultQualityGate gate;
    private RagProperties.Quality config;

    @BeforeEach
    void setUp() {
        config = new RagProperties.Quality();
        gate = new DefaultQualityGate(config);
    }

    private ParsedArtifact createArtifact(List<DocumentBlock> blocks) {
        return new ParsedArtifact(
            "doc-1", "test.pdf", "application/pdf",
            "test-engine", "1.0", "sha256:000", 1,
            null, null, null, null, null, null,
            blocks, null,
            ParsedArtifact.ArtifactStatus.SUCCESS, null, Instant.now()
        );
    }

    private static DocumentBlock block(String id, BlockType type, String text) {
        return new DocumentBlock(id, type, 1, 1, text, text, null,
                null, null, null, null, null);
    }

    @Nested
    @DisplayName("Block 级别规则")
    class BlockRules {

        @Test
        @DisplayName("HEADER type → REJECTED")
        void headerRejected() {
            ParsedArtifact result = gate.inspect(createArtifact(List.of(
                    block("b1", BlockType.HEADER, "页眉内容"))));

            assertEquals(BlockQuality.REJECTED, result.blocks().get(0).quality());
        }

        @Test
        @DisplayName("FOOTER type → REJECTED")
        void footerRejected() {
            ParsedArtifact result = gate.inspect(createArtifact(List.of(
                    block("b1", BlockType.FOOTER, "页脚内容"))));

            assertEquals(BlockQuality.REJECTED, result.blocks().get(0).quality());
        }

        @Test
        @DisplayName("PAGE_NUMBER → REJECTED")
        void pageNumberRejected() {
            ParsedArtifact result = gate.inspect(createArtifact(List.of(
                    block("b1", BlockType.PAGE_NUMBER, "123"))));

            assertEquals(BlockQuality.REJECTED, result.blocks().get(0).quality());
        }

        @Test
        @DisplayName("空文本 → REJECTED")
        void emptyTextRejected() {
            ParsedArtifact result = gate.inspect(createArtifact(List.of(
                    block("b1", BlockType.TEXT, ""))));

            assertEquals(BlockQuality.REJECTED, result.blocks().get(0).quality());
        }

        @Test
        @DisplayName("纯符号 → REJECTED")
        void pureSymbolsRejected() {
            ParsedArtifact result = gate.inspect(createArtifact(List.of(
                    block("b1", BlockType.TEXT, "###---"))));

            assertEquals(BlockQuality.REJECTED, result.blocks().get(0).quality());
        }

        @Test
        @DisplayName("乱码 → REJECTED")
        void garbledRejected() {
            ParsedArtifact result = gate.inspect(createArtifact(List.of(
                    block("b1", BlockType.TEXT,
                            "\u0001\u0002\u0003\u0004\u0005\u0006\u0007\u0008\u000B\u000C\u000E\u000F\u0010\u0011\u0012\u0013\u0014\u0015\u0016\u0017"))));

            assertEquals(BlockQuality.REJECTED, result.blocks().get(0).quality());
        }

        @Test
        @DisplayName("非标题块过短（<10字符）→ DEGRADED")
        void shortTextDegraded() {
            ParsedArtifact result = gate.inspect(createArtifact(List.of(
                    block("b1", BlockType.TEXT, "短"))));

            assertEquals(BlockQuality.DEGRADED, result.blocks().get(0).quality());
        }

        @Test
        @DisplayName("HEADING 块短文本 → ACCEPTED（不受长度限制）")
        void shortHeadingAccepted() {
            ParsedArtifact result = gate.inspect(createArtifact(List.of(
                    block("b1", BlockType.HEADING, "标题"))));

            assertEquals(BlockQuality.ACCEPTED, result.blocks().get(0).quality());
        }

        @Test
        @DisplayName("正常文本 → ACCEPTED")
        void normalTextAccepted() {
            ParsedArtifact result = gate.inspect(createArtifact(List.of(
                    block("b1", BlockType.TEXT,
                            "这是一段正常的文本内容，长度足够通过质量检查。"))));

            assertEquals(BlockQuality.ACCEPTED, result.blocks().get(0).quality());
        }

        @Test
        @DisplayName("TABLE 无行列结构 → DEGRADED")
        void brokenTableDegraded() {
            ParsedArtifact result = gate.inspect(createArtifact(List.of(
                    block("b1", BlockType.TABLE, "这不是表格格式"))));

            assertEquals(BlockQuality.DEGRADED, result.blocks().get(0).quality());
        }
    }

    @Nested
    @DisplayName("文档级别规则")
    class DocRules {

        @Test
        @DisplayName("全部 REJECTED → 不可索引")
        void allRejectedNotIndexable() {
            ParsedArtifact result = gate.inspect(createArtifact(List.of(
                    block("b1", BlockType.HEADER, "页眉"),
                    block("b2", BlockType.FOOTER, "页脚"))));

            assertNotNull(result.qualityReport());
            assertFalse(result.qualityReport().gate().indexable());
            assertEquals("no_accepted_blocks", result.qualityReport().gate().reason());
        }

        @Test
        @DisplayName("接受比例 < 阈值 → 不可索引")
        void lowAcceptedRatioNotIndexable() {
            List<DocumentBlock> blocks = new ArrayList<>();
            for (int i = 0; i < 10; i++) {
                blocks.add(block("b" + i, BlockType.TEXT, "短"));
            }
            blocks.add(block("b10", BlockType.TEXT,
                    "这是一段正常的文本内容，长度足够通过质量检查。"));

            ParsedArtifact result = gate.inspect(createArtifact(blocks));

            assertNotNull(result.qualityReport());
            assertFalse(result.qualityReport().gate().indexable());
        }

        @Test
        @DisplayName("全部正常 → 可索引")
        void allNormalIndexable() {
            ParsedArtifact result = gate.inspect(createArtifact(List.of(
                    block("b1", BlockType.TEXT,
                            "这是一段正常的文本内容，长度足够通过质量检查。"),
                    block("b2", BlockType.HEADING, "正常标题内容"),
                    block("b3", BlockType.TEXT,
                            "这是另一段正常的文本内容，长度足够通过质量检查。"))));

            assertNotNull(result.qualityReport());
            assertTrue(result.qualityReport().gate().indexable());
            assertEquals("all_checks_passed", result.qualityReport().gate().reason());
        }
    }

    @Nested
    @DisplayName("质量报告生成")
    class ReportGen {

        @Test
        @DisplayName("生成含 summary + issues 的 QualityReport")
        void reportHasSummaryAndIssues() {
            ParsedArtifact result = gate.inspect(createArtifact(List.of(
                    block("b1", BlockType.HEADER, "页眉"),
                    block("b2", BlockType.TEXT, "短"),
                    block("b3", BlockType.TEXT,
                            "这是一段正常的文本内容，长度足够通过质量检查。"))));

            QualityReport report = result.qualityReport();
            assertNotNull(report);
            assertEquals(1, report.summary().acceptedBlockCount());
            assertEquals(1, report.summary().degradedBlockCount());
            assertEquals(1, report.summary().rejectedBlockCount());
            assertEquals(2, report.issues().size());
        }
    }

    @Nested
    @DisplayName("乱码检测工具方法")
    class GarbleDetect {

        @Test
        @DisplayName("纯中文 → 乱码比例 0")
        void chineseTextNotGarbled() {
            assertEquals(0.0, DefaultQualityGate.calculateGarbledRatio("这是一段正常的中文内容"));
        }

        @Test
        @DisplayName("纯控制字符 → 乱码比例 1.0")
        void controlCharsGarbled() {
            assertEquals(1.0, DefaultQualityGate.calculateGarbledRatio("\u0001\u0002\u0003"));
        }

        @Test
        @DisplayName("空字符串 → 0")
        void emptyText() {
            assertEquals(0.0, DefaultQualityGate.calculateGarbledRatio(""));
        }
    }
}
