package com.winning.ihs.agentrt.rag.golden;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static com.winning.ihs.agentrt.rag.golden.ParseScoreResult.GateStatus;

class ParseGoldenScorerTest {

    private ObjectMapper MAPPER;
    private GoldenDocument golden;
    private ParseGoldenScorer scorer;

    @BeforeEach
    void setup() throws Exception {
        MAPPER = new ObjectMapper()
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        try (InputStream is = getClass().getResourceAsStream("/golden/med-report-001.json")) {
            golden = MAPPER.readValue(is, GoldenDocument.class);
        }
        scorer = new ParseGoldenScorer();
    }

    @Test
    void goldenAsPredictionYieldsPerfectScores() {
        var pred = perfectPrediction();
        var result = scorer.score(golden, pred);

        assertEquals(GateStatus.PASS, result.gateStatus());
        assertEquals(1.0, result.parseSuccessRate(), 1e-9);
        assertEquals(1.0, result.parserErrorVisibleRate(), 1e-9);
        assertEquals(1.0, result.regionRecall(), 1e-9);
        assertEquals(1.0, result.pageMetadataCoverage(), 1e-9);
        assertEquals(1.0, result.anchorHitRate(), 1e-9);
        assertEquals(1.0, result.readingOrderNed(), 1e-9);
        assertEquals(1.0, result.tableTeds(), 1e-9);
        assertEquals(1.0, result.tableTedsS(), 1e-9);
        assertEquals(0.0, result.garbledRatio(), 1e-9);
        assertTrue(result.failingThresholds().isEmpty());
    }

    @Test
    void missingAnchorLowersTextNed() {
        var pred = perfectPrediction();
        var page1 = pred.pages().get(0);
        var modified = new PredictedDocument.PredictedPage(
                page1.page(), page1.detectedTitle(), page1.detectedText(),
                page1.detectedTable(), page1.detectedFigure(), page1.detectedFormula(),
                page1.readingOrderLabels(),
                "some text without anchors",  // strip both must_contain anchors
                page1.garbledBlockCount(), page1.hasPageNumberMetadata()
        );
        var pred2 = replacePage(pred, 0, modified);

        var result = scorer.score(golden, pred2);

        assertTrue(result.anchorHitRate() < 1.0, "anchorHitRate should drop when anchors missing");
        assertTrue(result.anchorHitRate() > 0.0);
    }

    @Test
    void wrongReadingOrderLowersReadingOrderNed() {
        var pred = perfectPrediction();
        var page1 = pred.pages().get(0);
        var reversed = new ArrayList<>(page1.readingOrderLabels());
        reversed.sort((a, b) -> -1);
        var modified = new PredictedDocument.PredictedPage(
                page1.page(), page1.detectedTitle(), page1.detectedText(),
                page1.detectedTable(), page1.detectedFigure(), page1.detectedFormula(),
                reversed, page1.extractedText(),
                page1.garbledBlockCount(), page1.hasPageNumberMetadata()
        );
        var pred2 = replacePage(pred, 0, modified);

        var result = scorer.score(golden, pred2);

        assertTrue(result.readingOrderNed() < 1.0);
    }

    @Test
    void missingPageNumberMetadataLowersCoverage() {
        var pred = perfectPrediction();
        var pages = pred.pages().stream()
                .map(p -> new PredictedDocument.PredictedPage(
                        p.page(), p.detectedTitle(), p.detectedText(),
                        p.detectedTable(), p.detectedFigure(), p.detectedFormula(),
                        p.readingOrderLabels(), p.extractedText(),
                        p.garbledBlockCount(), false))
                .toList();
        var pred2 = new PredictedDocument(pred.docId(), pred.parseSuccess(),
                pred.errorMessage(), pages);

        var result = scorer.score(golden, pred2);

        assertEquals(0.0, result.pageMetadataCoverage(), 1e-9);
        assertEquals(GateStatus.FAIL, result.gateStatus());
        assertTrue(result.failingThresholds().contains("page_metadata_coverage"));
    }

    @Test
    void partialMetadataCoverage() {
        var pred = perfectPrediction();
        var pages = pred.pages().stream()
                .map(p -> new PredictedDocument.PredictedPage(
                        p.page(), p.detectedTitle(), p.detectedText(),
                        p.detectedTable(), p.detectedFigure(), p.detectedFormula(),
                        p.readingOrderLabels(), p.extractedText(),
                        p.garbledBlockCount(), p.page() == 1))
                .toList();
        var pred2 = new PredictedDocument(pred.docId(), pred.parseSuccess(),
                pred.errorMessage(), pages);

        var result = scorer.score(golden, pred2);

        assertTrue(result.pageMetadataCoverage() > 0.0);
        assertTrue(result.pageMetadataCoverage() < 1.0);
    }

    @Test
    void parseFailureWithErrorMessageHasErrorVisible() {
        var pred = new PredictedDocument(
                golden.getDocId(), false, "timeout exceeded", List.of());

        var result = scorer.score(golden, pred);

        assertEquals(0.0, result.parseSuccessRate(), 1e-9);
        assertEquals(1.0, result.parserErrorVisibleRate(), 1e-9);
        assertEquals(GateStatus.FAIL, result.gateStatus());
        assertTrue(result.failingThresholds().contains("parse_success_rate"));
    }

    @Test
    void silentParseFailureFailsErrorVisibleGate() {
        var pred = new PredictedDocument(
                golden.getDocId(), false, null, List.of());

        var result = scorer.score(golden, pred);

        assertEquals(0.0, result.parseSuccessRate(), 1e-9);
        assertEquals(0.0, result.parserErrorVisibleRate(), 1e-9);
        assertTrue(result.failingThresholds().contains("parser_error_visible_rate"));
    }

    @Test
    void garbledBlocksRaiseGarbledRatio() {
        var pred = perfectPrediction();
        var pages = pred.pages().stream()
                .map(p -> new PredictedDocument.PredictedPage(
                        p.page(), p.detectedTitle(), p.detectedText(),
                        p.detectedTable(), p.detectedFigure(), p.detectedFormula(),
                        p.readingOrderLabels(), p.extractedText(),
                        p.totalBlocks(), // all blocks garbled on every page
                        p.hasPageNumberMetadata()
                ))
                .toList();
        var pred2 = new PredictedDocument(pred.docId(), pred.parseSuccess(),
                pred.errorMessage(), pages);

        var result = scorer.score(golden, pred2);

        assertEquals(1.0, result.garbledRatio(), 1e-9);
        assertTrue(result.failingThresholds().contains("garbled_ratio"));
    }

    @Test
    void regionRecallMissingPageLowersScore() {
        var pred = perfectPrediction();
        // drop page 2
        var pages = List.of(pred.pages().get(0));
        var pred2 = new PredictedDocument(pred.docId(), pred.parseSuccess(),
                pred.errorMessage(), pages);

        var result = scorer.score(golden, pred2);

        assertTrue(result.regionRecall() < 1.0);
        assertTrue(result.regionRecall() > 0.0);
    }

    @Test
    void mustNotContainFoundGeneratesWarning() {
        var pred = perfectPrediction();
        var page1 = pred.pages().get(0);
        var modified = new PredictedDocument.PredictedPage(
                page1.page(), page1.detectedTitle(), page1.detectedText(),
                page1.detectedTable(), page1.detectedFigure(), page1.detectedFormula(),
                page1.readingOrderLabels(),
                "第1页 共3页 血常规检查报告 白细胞计数", // contains must_not_contain value
                page1.garbledBlockCount(), page1.hasPageNumberMetadata()
        );
        var pred2 = replacePage(pred, 0, modified);

        var result = scorer.score(golden, pred2);

        assertFalse(result.warnings().isEmpty());
        assertTrue(result.warnings().get(0).contains("must_not_anchor"));
    }

    @Test
    void quotedAnchorMatchesUnquotedPredictionText() {
        var page = golden.getPages().get(0);
        page.setTextAnchors(List.of(anchor("must_contain", "\"function canvasApp()")));
        golden.setPages(List.of(page));
        var predPage = new PredictedDocument.PredictedPage(
                page.getPage(), 0, 1, 0, 0, 0,
                List.of("text"), "function canvasApp() { return; }", 0, true);
        var pred = new PredictedDocument(golden.getDocId(), true, null, List.of(predPage));

        var result = scorer.score(golden, pred);

        assertEquals(1.0, result.anchorHitRate(), 1e-9);
    }

    @Test
    void mathAnchorMatchesDifferentLatexSpacing() {
        var page = golden.getPages().get(0);
        page.setTextAnchors(List.of(anchor("must_contain", "equation $a_1 + a_2 + a_3 = 20$")));
        golden.setPages(List.of(page));
        var predPage = new PredictedDocument.PredictedPage(
                page.getPage(), 0, 1, 0, 0, 0,
                List.of("text"), "equation $ a1+a2+a3=20 $", 0, true);
        var pred = new PredictedDocument(golden.getDocId(), true, null, List.of(predPage));

        var result = scorer.score(golden, pred);

        assertEquals(1.0, result.anchorHitRate(), 1e-9);
    }

    @Test
    void docIdMismatchGeneratesWarning() {
        var pred = new PredictedDocument(
                "wrong-doc-id", true, null, List.of());

        var result = scorer.score(golden, pred);
        assertFalse(result.warnings().isEmpty());
        assertTrue(result.warnings().get(0).contains("docId mismatch"));
    }

    @Test
    void noPagesNoAnchorsGivesPerfect() {
        var empty = new GoldenDocument();
        empty.setDocId("empty");
        empty.setGuidelineVersion("1.0");
        empty.setSourcePath("dummy.pdf");
        empty.setDocType("lab_report");
        empty.setDifficulty(List.of("plain"));
        empty.setLanguage("zh");
        empty.setAnnotator("a");
        empty.setReviewedBy("b");
        empty.setAnnotatedAt("2026-07-08");
        empty.setPages(List.of());
        empty.setDocLevel(new GoldenDocument.DocLevel());
        empty.getDocLevel().setHasTextLayer(true);
        empty.getDocLevel().setExpectedOcr(false);
        empty.getDocLevel().setKnownIssues(List.of());

        var pred = new PredictedDocument("empty", true, null, List.of());

        var result = scorer.score(empty, pred);

        assertEquals(GateStatus.PASS, result.gateStatus());
        assertEquals(1.0, result.regionRecall(), 1e-9);
        assertEquals(1.0, result.anchorHitRate(), 1e-9);
        assertEquals(1.0, result.readingOrderNed(), 1e-9);
        assertEquals(0.0, result.garbledRatio(), 1e-9);
    }

    // -- helpers --

    private PredictedDocument perfectPrediction() {
        var pages = golden.getPages().stream()
                .map(this::toPerfectPage)
                .toList();
        return new PredictedDocument(golden.getDocId(), true, null, pages);
    }

    private PredictedDocument.PredictedPage toPerfectPage(GoldenDocument.PageAnnotation gp) {
        var regions = gp.getRegions();
        String text = buildAnchorText(gp);
        return new PredictedDocument.PredictedPage(
                gp.getPage(),
                regions.getTitle(),
                regions.getText(),
                regions.getTable(),
                regions.getFigure(),
                regions.getFormula(),
                gp.getReadingOrder(),
                text,
                0,
                true,
                buildTables(gp)
        );
    }

    private List<PredictedDocument.PredictedTable> buildTables(GoldenDocument.PageAnnotation gp) {
        if (gp.getTables() == null) return List.of();
        return gp.getTables().stream()
                .filter(t -> t.getHtml() != null && !t.getHtml().isBlank())
                .map(t -> new PredictedDocument.PredictedTable(t.getTableId(), t.getHtml()))
                .toList();
    }

    private String buildAnchorText(GoldenDocument.PageAnnotation gp) {
        var sb = new StringBuilder();
        var anchors = gp.getTextAnchors();
        if (anchors != null) {
            for (var a : anchors) {
                sb.append(a.getValue()).append(" ");
            }
        }
        return sb.toString();
    }

    private GoldenDocument.TextAnchor anchor(String type, String value) {
        var anchor = new GoldenDocument.TextAnchor();
        anchor.setType(type);
        anchor.setValue(value);
        anchor.setPage(1);
        return anchor;
    }

    private PredictedDocument replacePage(PredictedDocument pred, int idx,
                                          PredictedDocument.PredictedPage newPage) {
        var pages = new ArrayList<>(pred.pages());
        pages.set(idx, newPage);
        return new PredictedDocument(pred.docId(), pred.parseSuccess(),
                pred.errorMessage(), pages);
    }
}
