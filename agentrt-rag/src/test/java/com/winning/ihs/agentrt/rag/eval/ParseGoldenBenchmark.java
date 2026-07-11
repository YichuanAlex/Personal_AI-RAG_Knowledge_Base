package com.winning.ihs.agentrt.rag.eval;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.rag.golden.GoldenDocument;
import com.winning.ihs.agentrt.rag.golden.ParseBenchmarkReportWriter;
import com.winning.ihs.agentrt.rag.golden.ParseGoldenScorer;
import com.winning.ihs.agentrt.rag.golden.ParseScoreResult;
import com.winning.ihs.agentrt.rag.golden.PredictedDocument;
import com.winning.ihs.agentrt.rag.spi.DocumentBlock;
import com.winning.ihs.agentrt.rag.spi.ParsedArtifact;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ParseGoldenBenchmark {

    private static final ObjectMapper mapper = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    @Test
    void selfCheckGoldenAsPredictionWritesReport() throws Exception {
        GoldenDocument golden = loadGolden("/golden/med-report-001.json");
        PredictedDocument prediction = goldenAsPrediction(golden);
        ParseScoreResult result = new ParseGoldenScorer().score(golden, prediction);

        Path reportDir = Path.of("target", "parse-golden-report");
        ParseBenchmarkReportWriter writer = new ParseBenchmarkReportWriter();
        writer.writeDocumentReport(reportDir, "selfcheck", result);
        var summary = writer.writeSummary(reportDir, "selfcheck", "golden", List.of(result));

        assertEquals(ParseScoreResult.GateStatus.PASS, result.gateStatus(), result.failingThresholds().toString());
        assertEquals(ParseScoreResult.GateStatus.PASS, summary.overallGate());
        assertEquals(1, summary.totalDocs());
    }

@Test
    void selfCheckConvertedOmniDocBenchGoldenSet() throws Exception {
        Path goldenDir = Path.of("golden", "omnidocbench");
        assertTrue(Files.isDirectory(goldenDir), "missing converted OmniDocBench golden dir: " + goldenDir.toAbsolutePath());

        ParseGoldenScorer scorer = new ParseGoldenScorer();
        List<ParseScoreResult> results = new ArrayList<>();
        try (var stream = Files.list(goldenDir)) {
            for (Path file : stream.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                GoldenDocument golden = mapper.readValue(file.toFile(), GoldenDocument.class);
                PredictedDocument prediction = goldenAsPrediction(golden);
                ParseScoreResult result = scorer.score(golden, prediction);
                assertEquals(ParseScoreResult.GateStatus.PASS, result.gateStatus(), file + " " + result.failingThresholds());
                results.add(result);
            }
        }

        assertFalse(results.isEmpty(), "no OmniDocBench golden files found");
        Path reportDir = Path.of("target", "parse-golden-report");
        ParseBenchmarkReportWriter writer = new ParseBenchmarkReportWriter();
        for (ParseScoreResult result : results) writer.writeDocumentReport(reportDir, "omnidocbench-selfcheck", result);
        var summary = writer.writeSummary(reportDir, "omnidocbench-selfcheck", "converted", results);

        assertEquals(ParseScoreResult.GateStatus.PASS, summary.overallGate());
        assertEquals(results.size(), summary.totalDocs());
    }

    @Test
    void multiPageScoringCrossPageMatching() {
        // Build a synthetic 2-page golden document
        GoldenDocument golden = new GoldenDocument();
        golden.setDocId("multi-page-test");
        golden.setSourcePath("test:multi-page-test.pdf");
        golden.setDocType("test");
        golden.setLanguage("en");
        golden.setPageCount(2);

        // Page 1: text region with anchors "hello" and "world", one table
        var page1Regions = new GoldenDocument.RegionCounts();
        page1Regions.setText(2);
        page1Regions.setTable(1);

        var page1Anchor1 = new GoldenDocument.TextAnchor();
        page1Anchor1.setType("must_contain");
        page1Anchor1.setValue("hello");
        page1Anchor1.setPage(1);
        var page1Anchor2 = new GoldenDocument.TextAnchor();
        page1Anchor2.setType("must_contain");
        page1Anchor2.setValue("world");
        page1Anchor2.setPage(1);

        var page1Table = new GoldenDocument.TableAnnotation();
        page1Table.setTableId("t1");
        page1Table.setHtml("<table><tr><td>a</td><td>b</td></tr></table>");

        var page1 = new GoldenDocument.PageAnnotation();
        page1.setPage(1);
        page1.setRegions(page1Regions);
        page1.setReadingOrder(List.of("text", "table"));
        page1.setTextAnchors(List.of(page1Anchor1, page1Anchor2));
        page1.setTables(List.of(page1Table));

        // Page 2: title + text, no tables
        var page2Regions = new GoldenDocument.RegionCounts();
        page2Regions.setTitle(1);
        page2Regions.setText(1);

        var page2Anchor1 = new GoldenDocument.TextAnchor();
        page2Anchor1.setType("must_contain");
        page2Anchor1.setValue("page2content");
        page2Anchor1.setPage(2);

        var page2 = new GoldenDocument.PageAnnotation();
        page2.setPage(2);
        page2.setRegions(page2Regions);
        page2.setReadingOrder(List.of("title", "text"));
        page2.setTextAnchors(List.of(page2Anchor1));

        golden.setPages(List.of(page1, page2));

        // Perfect prediction: all anchors found, reading order matches, tables match
        var predPage1 = new PredictedDocument.PredictedPage(
                1, 0, 2, 1, 0, 0,
                List.of("text", "table"),
                "hello world extra content",
                0, true,
                List.of(new PredictedDocument.PredictedTable("t1", "<table><tr><td>a</td><td>b</td></tr></table>")));
        var predPage2 = new PredictedDocument.PredictedPage(
                2, 1, 1, 0, 0, 0,
                List.of("title", "text"),
                "page2content more text",
                0, true,
                List.of());

        PredictedDocument prediction = new PredictedDocument("multi-page-test", true, null,
                List.of(predPage1, predPage2));

        ParseScoreResult result = new ParseGoldenScorer().score(golden, prediction);
        assertEquals(ParseScoreResult.GateStatus.PASS, result.gateStatus(), result.failingThresholds().toString());
        assertEquals(1.0, result.anchorHitRate(), "all anchors should match");
        assertEquals(1.0, result.readingOrderNed(), "reading order should match");
        assertEquals(1.0, result.regionRecall(), "region recall should match");
        assertNotNull(result.tableTeds(), "table TEDS should be computed");
        assertEquals(1.0, result.tableTeds(), 0.001, "table TEDS perfect match");

        // --- Test: anchor on wrong page should NOT match ---
        var predPage1WrongAnchor = new PredictedDocument.PredictedPage(
                1, 0, 2, 1, 0, 0,
                List.of("text", "table"),
                "page2content", // page2's anchor text, but on page 1
                0, true,
                List.of(new PredictedDocument.PredictedTable("t1", "<table><tr><td>a</td><td>b</td></tr></table>")));
        var predPage2Empty = new PredictedDocument.PredictedPage(
                2, 1, 1, 0, 0, 0,
                List.of("title", "text"),
                "",
                0, true,
                List.of());

        PredictedDocument wrongPagePrediction = new PredictedDocument("multi-page-test", true, null,
                List.of(predPage1WrongAnchor, predPage2Empty));

        ParseScoreResult wrongResult = new ParseGoldenScorer().score(golden, wrongPagePrediction);
        // "hello" and "world" are on golden page 1; pred page 1 has "page2content" -> miss
        // "page2content" is on golden page 2; pred page 2 is empty -> miss
        assertEquals(0.0, wrongResult.anchorHitRate(), 0.001, "wrong page anchors should not match");
    }


    private static PredictedDocument goldenAsPrediction(GoldenDocument golden) {
        List<PredictedDocument.PredictedPage> pages = golden.getPages().stream()
                .map(page -> new PredictedDocument.PredictedPage(
                        page.getPage(),
                        page.getRegions().getTitle(),
                        page.getRegions().getText(),
                        page.getRegions().getTable(),
                        page.getRegions().getFigure(),
                        page.getRegions().getFormula(),
                        page.getReadingOrder(),
                        anchorText(page),
                        0,
                        true,
                        tables(page)))
                .toList();
        return new PredictedDocument(golden.getDocId(), true, null, pages);
    }

    private static GoldenDocument loadGolden(String resourcePath) throws Exception {
        try (InputStream is = ParseGoldenBenchmark.class.getResourceAsStream(resourcePath)) {
            assertNotNull(is, "missing resource: " + resourcePath);
            return mapper.readValue(is, GoldenDocument.class);
        }
    }

    private static String anchorText(GoldenDocument.PageAnnotation page) {
        if (page.getTextAnchors() == null) return "";
        StringBuilder text = new StringBuilder();
        for (var anchor : page.getTextAnchors()) {
            if ("must_contain".equals(anchor.getType())) text.append(anchor.getValue()).append(' ');
        }
        return text.toString();
    }

    private static List<PredictedDocument.PredictedTable> tables(GoldenDocument.PageAnnotation page) {
        if (page.getTables() == null) return List.of();
        return page.getTables().stream()
                .filter(t -> t.getHtml() != null && !t.getHtml().isBlank())
                .map(t -> new PredictedDocument.PredictedTable(t.getTableId(), t.getHtml()))
                .toList();
    }

    // ===== T6: Parser Semantic Unit Test（通用 8 类断言） =====

    private static final List<String> SEMANTIC_GOLDENS = List.of(
            "/golden/semantic/psc-eaf5bc0e.json",
            "/golden/semantic/neonate-795e46ca.json",
            "/golden/semantic/ami-af3456bb.json");

    @Test
    void semanticAssertions_passForAllThemes() throws Exception {
        for (String res : SEMANTIC_GOLDENS) {
            ParserSemanticGolden golden = ParserSemanticGolden.load(res);
            ParsedArtifact artifact = LegacyPaddleResLoader.loadArtifact(golden.fixtures(), golden.docId());
            var results = SemanticAssertionRunner.run(artifact, golden.assertions());
            var failed = results.stream().filter(r -> !r.passed()).toList();
            assertEquals(List.of(), failed,
                    golden.theme() + " [" + golden.boundaries() + "] 断言应全通过，失败: " + failed);
        }
    }

    @Test
    void semanticAssertions_selfCheckFailability() throws Exception {
        for (String res : SEMANTIC_GOLDENS) {
            ParserSemanticGolden golden = ParserSemanticGolden.load(res);
            ParsedArtifact artifact = LegacyPaddleResLoader.loadArtifact(golden.fixtures(), golden.docId());

            // 1) golden-as-prediction 必须全通过（尺子对准）
            var passResults = SemanticAssertionRunner.run(artifact, golden.assertions());
            assertTrue(passResults.stream().allMatch(SemanticAssertionRunner.AssertionResult::passed),
                    golden.theme() + " 真实 fixture 应全通过: " + passResults);

            // 2) 构造损坏预测（全部 block pageNumber=0）→ 至少一条断言必须 FAIL（非恒 PASS）
            ParsedArtifact broken = stripPageGrounding(artifact);
            var brokenResults = SemanticAssertionRunner.run(broken, golden.assertions());
            boolean anyFailed = brokenResults.stream().anyMatch(r -> !r.passed());
            assertTrue(anyFailed,
                    golden.theme() + " 损坏预测(页码清零)应触发断言失败，但全部通过 → 断言恒 PASS 不可接受: "
                            + brokenResults);
        }
    }

    private static ParsedArtifact stripPageGrounding(ParsedArtifact artifact) {
        List<DocumentBlock> stripped = artifact.blocks().stream()
                .map(b -> new DocumentBlock(
                        b.id(), b.type(), 0, b.order(), b.text(), b.markdown(),
                        b.html(), b.bbox(), b.headingPath(), b.assetPath(), b.metadata(), b.quality()))
                .toList();
        return new ParsedArtifact(artifact.docId(), artifact.fileName(), artifact.mimeType(),
                artifact.parserName(), artifact.parserVersion(), artifact.fileHash(), artifact.pageCount(),
                artifact.parsedMarkdownPath(), artifact.blocksPath(), artifact.contentListPath(),
                artifact.qualityReportPath(), artifact.assetsDir(), artifact.rawJsonPath(),
                stripped, artifact.qualityReport(), artifact.status(), artifact.errorMessage(), artifact.parsedAt());
    }
}
