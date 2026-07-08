package com.winning.ihs.agentrt.rag.golden;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.rag.spi.DocumentBlock;
import com.winning.ihs.agentrt.rag.spi.QualityReport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ParseInspectionRunLoaderTest {
    private static final ObjectMapper mapper = new ObjectMapper();

    @TempDir
    Path tempDir;

    @Test
    void loadsGoldenAndPersistedArtifacts() throws Exception {
        Path goldenDir = tempDir.resolve("golden");
        Path runDir = tempDir.resolve("run-1");
        Files.createDirectories(goldenDir);
        Files.createDirectories(runDir.resolve("doc-1/s4"));
        Files.createDirectories(runDir.resolve("doc-1/s5"));

        mapper.writerWithDefaultPrettyPrinter().writeValue(goldenDir.resolve("doc-1.json").toFile(), golden("doc-1"));
        Files.writeString(runDir.resolve("doc-1/parsed.md"), "# 报告标题\n白细胞 6.5");
        Files.writeString(runDir.resolve("doc-1/blocks.jsonl"), mapper.writeValueAsString(block("b1", "报告标题")) + "\nnot-json\n");
        mapper.writeValue(runDir.resolve("doc-1/quality.json").toFile(), quality());
        mapper.writeValue(runDir.resolve("doc-1/res.json").toFile(), Map.of("source", "res"));
        mapper.writeValue(runDir.resolve("doc-1/ledger.json").toFile(), Map.of("detected", 3, "recognized", 2, "dropped", 1));
        mapper.writeValue(runDir.resolve("doc-1/score.json").toFile(), score("doc-1"));
        Files.writeString(runDir.resolve("doc-1/page-1.png"), "image");
        Files.writeString(runDir.resolve("doc-1/page-1-overlay.png"), "image");
        Files.writeString(runDir.resolve("doc-1/s4/region-s4-1.png"), "image");
        Files.writeString(runDir.resolve("doc-1/s5/region-s5-1.png"), "image");
        Files.writeString(runDir.resolve("doc-1/s5/region-s5-1.txt"), "识别文本");

        var run = new ParseInspectionRunLoader().load(runDir, goldenDir, null);

        assertEquals("run-1", run.runId());
        assertEquals(1, run.documents().size());
        var doc = run.documents().get(0);
        assertEquals("doc-1", doc.docId());
        assertTrue(doc.parsedMarkdown().contains("白细胞"));
        assertEquals(1, doc.blocks().size());
        assertEquals("报告标题", doc.blocks().get(0).text());
        assertNotNull(doc.quality());
        assertNotNull(doc.resJson());
        assertNotNull(doc.ledgerJson());
        assertNotNull(doc.score());
        assertEquals(1, doc.pageImages().size());
        assertEquals(1, doc.overlays().size());
        assertEquals(1, doc.s4Crops().size());
        assertEquals("识别文本", doc.s5Pairs().get(0).text());
        assertTrue(doc.warnings().contains("BAD_BLOCKS_JSONL_LINE 2"));
        assertFalse(doc.missingStates().contains("MISSING_ARTIFACT_DIR"));
    }

    @Test
    void representsMissingOptionalFiles() throws Exception {
        Path goldenDir = tempDir.resolve("golden");
        Path runDir = tempDir.resolve("run-2");
        Files.createDirectories(goldenDir);
        Files.createDirectories(runDir.resolve("doc-2"));
        mapper.writeValue(goldenDir.resolve("doc-2.json").toFile(), golden("doc-2"));

        var doc = new ParseInspectionRunLoader().load(runDir, goldenDir, null).documents().get(0);

        assertTrue(doc.missingStates().contains("MISSING_PARSED_MD"));
        assertTrue(doc.missingStates().contains("MISSING_BLOCKS_JSONL"));
        assertTrue(doc.missingStates().contains("MISSING_QUALITY_JSON"));
        assertTrue(doc.missingStates().contains("MISSING_RES_JSON"));
        assertTrue(doc.missingStates().contains("MISSING_LEDGER_JSON"));
        assertTrue(doc.missingStates().contains("MISSING_SCORE_JSON"));
        assertTrue(doc.missingStates().contains("MISSING_PAGE_IMAGE"));
        assertTrue(doc.missingStates().contains("MISSING_OVERLAY_IMAGE"));
        assertTrue(doc.missingStates().contains("MISSING_S4_CROPS"));
        assertTrue(doc.missingStates().contains("MISSING_S5_PAIRS"));
    }

    @Test
    void rejectsEscapingPathsInJsonArtifacts() throws Exception {
        Path goldenDir = tempDir.resolve("golden");
        Path runDir = tempDir.resolve("run-3");
        Files.createDirectories(goldenDir);
        Files.createDirectories(runDir.resolve("doc-3"));
        mapper.writeValue(goldenDir.resolve("doc-3.json").toFile(), golden("doc-3"));
        mapper.writeValue(runDir.resolve("doc-3/res.json").toFile(), Map.of("cropPath", "../outside.png"));

        var doc = new ParseInspectionRunLoader().load(runDir, goldenDir, null).documents().get(0);

        assertTrue(doc.warnings().contains("PATH_ESCAPE res.json cropPath"));
    }

    private static GoldenDocument golden(String docId) {
        GoldenDocument golden = new GoldenDocument();
        golden.setDocId(docId);
        golden.setSourcePath("golden/pdfs/" + docId + ".pdf");
        golden.setDocType("lab_report");
        golden.setDifficulty(List.of("scanned"));
        golden.setLanguage("zh");
        golden.setPageCount(1);
        golden.setAnnotator("a");
        golden.setReviewedBy("r");
        golden.setAnnotatedAt("2026-07-08");
        golden.setGuidelineVersion("1.0");

        GoldenDocument.RegionCounts regions = new GoldenDocument.RegionCounts();
        regions.setTitle(1);
        regions.setText(1);
        GoldenDocument.TextAnchor anchor = new GoldenDocument.TextAnchor();
        anchor.setType("must_contain");
        anchor.setValue("白细胞");
        anchor.setPage(1);
        GoldenDocument.PageAnnotation page = new GoldenDocument.PageAnnotation();
        page.setPage(1);
        page.setRegions(regions);
        page.setReadingOrder(List.of("title", "text"));
        page.setTextAnchors(List.of(anchor));
        page.setTables(List.of());
        page.setFormulas(List.of());
        golden.setPages(List.of(page));
        return golden;
    }

    private static DocumentBlock block(String id, String text) {
        return new DocumentBlock(id, DocumentBlock.BlockType.TEXT, 1, 1, text, text, null, null,
                List.of(), null, Map.of(), DocumentBlock.BlockQuality.ACCEPTED);
    }

    private static QualityReport quality() {
        var summary = new QualityReport.QualitySummary(1, 2, 1, 0, 1, 0, 0, true);
        var gate = new QualityReport.GateResult(true, "pass");
        return new QualityReport("doc-1", "parser", "pass", 0.9, summary, List.of(), gate);
    }

    private static ParseScoreResult score(String docId) {
        return new ParseScoreResult(docId, true, 1.0, 1.0, 0.8, 1.0,
                0.75, 0.6, 0.1, 0.5, null, 0, List.of(), ParseScoreResult.GateStatus.FAIL,
                List.of("reading_order_NED"));
    }
}
