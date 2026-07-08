package com.winning.ihs.agentrt.rag.golden;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.rag.spi.DocumentBlock;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ParseInspectionReportWriterTest {
    private static final ObjectMapper mapper = new ObjectMapper();

    @TempDir
    Path tempDir;

    @Test
    void writesIndexAndDocumentPages() throws Exception {
        Path goldenDir = tempDir.resolve("golden");
        Path runDir = tempDir.resolve("run");
        Path outDir = tempDir.resolve("out");
        Files.createDirectories(goldenDir);
        Files.createDirectories(runDir.resolve("doc-1/s5"));
        mapper.writeValue(goldenDir.resolve("doc-1.json").toFile(), golden("doc-1", "白细胞"));
        Files.writeString(runDir.resolve("doc-1/parsed.md"), "白细胞 <script>");
        Files.writeString(runDir.resolve("doc-1/blocks.jsonl"), mapper.writeValueAsString(block("b1", DocumentBlock.BlockType.HEADING, "报告标题")) + "\n");
        mapper.writeValue(runDir.resolve("doc-1/score.json").toFile(), score("doc-1", 0));
        mapper.writeValue(runDir.resolve("doc-1/ledger.json").toFile(), Map.of("detected", 2, "recognized", 1, "dropped", 1, "status", "SILENT_LOSS"));
        mapper.writeValue(runDir.resolve("doc-1/res.json").toFile(), Map.of("ok", true));
        Files.writeString(runDir.resolve("doc-1/page-1.png"), "image");
        Files.writeString(runDir.resolve("doc-1/page-1-overlay.png"), "image");
        Files.writeString(runDir.resolve("doc-1/s5/region-s5-1.png"), "image");
        Files.writeString(runDir.resolve("doc-1/s5/region-s5-1.txt"), "crop text");

        var run = new ParseInspectionRunLoader().load(runDir, goldenDir, null);
        new ParseInspectionReportWriter().write(outDir, run);

        String index = Files.readString(outDir.resolve("index.html"));
        String doc = Files.readString(outDir.resolve("docs/doc-1.html"));
        assertTrue(index.contains("SILENT_LOSS"));
        assertTrue(index.contains("risk-silent-loss"));
        assertTrue(index.contains("anchorHitRate"));
        assertTrue(index.contains("reading_order_NED"));
        assertTrue(index.contains("table_TEDS"));
        assertTrue(index.contains("droppedRegionCount"));
        assertTrue(doc.contains("Visual Stages"));
        assertTrue(doc.contains("S5 Crop Text"));
        assertTrue(doc.contains("Golden must_contain"));
        assertTrue(doc.contains("Reading Order"));
        assertTrue(doc.contains("Conservation Ledger"));
        assertTrue(doc.contains("HIT"));
        assertTrue(doc.contains("crop text"));
        assertTrue(doc.contains("&lt;script&gt;"));
    }

    @Test
    void listsMissingArtifactDocsAndEscapesMissedAnchors() throws Exception {
        Path goldenDir = tempDir.resolve("golden");
        Path runDir = tempDir.resolve("run");
        Path outDir = tempDir.resolve("out");
        Files.createDirectories(goldenDir);
        Files.createDirectories(runDir);
        mapper.writeValue(goldenDir.resolve("doc-2.json").toFile(), golden("doc-2", "<danger>"));

        var run = new ParseInspectionRunLoader().load(runDir, goldenDir, null);
        new ParseInspectionReportWriter().write(outDir, run);

        String index = Files.readString(outDir.resolve("index.html"));
        String doc = Files.readString(outDir.resolve("docs/doc-2.html"));
        assertTrue(index.contains("MISSING_ARTIFACT_DIR"));
        assertTrue(doc.contains("MISS"));
        assertTrue(doc.contains("&lt;danger&gt;"));
        assertTrue(doc.contains("MISSING_LEDGER_JSON"));
    }

    private static GoldenDocument golden(String docId, String anchorText) {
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
        var regions = new GoldenDocument.RegionCounts();
        regions.setTitle(1);
        regions.setText(1);
        var anchor = new GoldenDocument.TextAnchor();
        anchor.setType("must_contain");
        anchor.setValue(anchorText);
        anchor.setPage(1);
        var page = new GoldenDocument.PageAnnotation();
        page.setPage(1);
        page.setRegions(regions);
        page.setReadingOrder(List.of("title", "text"));
        page.setTextAnchors(List.of(anchor));
        page.setTables(List.of());
        page.setFormulas(List.of());
        golden.setPages(List.of(page));
        return golden;
    }

    private static DocumentBlock block(String id, DocumentBlock.BlockType type, String text) {
        return new DocumentBlock(id, type, 1, 1, text, text, null, null,
                List.of(), null, Map.of(), DocumentBlock.BlockQuality.ACCEPTED);
    }

    private static ParseScoreResult score(String docId, int dropped) {
        return new ParseScoreResult(docId, true, 1.0, 1.0, 1.0, 1.0,
                1.0, 0.8, 0.0, 0.7, null, dropped, List.of(), ParseScoreResult.GateStatus.PASS, List.of());
    }
}
