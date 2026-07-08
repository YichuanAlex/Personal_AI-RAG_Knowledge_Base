package com.winning.ihs.agentrt.rag.golden;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class GoldenSchemaValidationTest {

    private static ObjectMapper MAPPER;
    private GoldenDocument doc;

    @BeforeEach
    void setup() throws Exception {
        MAPPER = new ObjectMapper()
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        try (InputStream is = GoldenSchemaValidationTest.class
                .getResourceAsStream("/golden/med-report-001.json")) {
            doc = MAPPER.readValue(is, GoldenDocument.class);
        }
    }

    @Test
    void validFixtureShouldPass() {
        var result = GoldenValidator.validate(doc);
        assertTrue(result.isValid(), "valid fixture should pass, errors: " + result.errors());
    }

    @Test
    void guidelineVersionMustBe1_0() {
        doc.setGuidelineVersion("2.0");
        var result = GoldenValidator.validate(doc);
        assertFalse(result.isValid());
        assertTrue(result.errors().stream().anyMatch(e -> e.contains("guidelineVersion")),
                "must reject non-1.0 guidelineVersion");
    }

    @Test
    void requiredFieldsMustNotBeNull() {
        doc.setDocId(null);
        var result = GoldenValidator.validate(doc);
        assertFalse(result.isValid());
        assertTrue(result.errors().stream().anyMatch(e -> e.contains("docId")));
    }

    @Test
    void docTypeMustNotBeNull() {
        doc.setDocType(null);
        var result = GoldenValidator.validate(doc);
        assertFalse(result.isValid());
        assertTrue(result.errors().stream().anyMatch(e -> e.contains("docType")));
    }

    @Test
    void sourcePathMustNotBeBlank() {
        doc.setSourcePath("  ");
        var result = GoldenValidator.validate(doc);
        assertFalse(result.isValid());
        assertTrue(result.errors().stream().anyMatch(e -> e.contains("sourcePath")));
    }

    @Test
    void pagesMustNotBeNull() {
        doc.setPages(null);
        var result = GoldenValidator.validate(doc);
        assertFalse(result.isValid());
        assertTrue(result.errors().stream().anyMatch(e -> e.contains("pages")));
    }

    @Test
    void pageMustBe1Based() {
        doc.getPages().get(0).setPage(0);
        var result = GoldenValidator.validate(doc);
        assertFalse(result.isValid());
        assertTrue(result.errors().stream().anyMatch(e -> e.contains("page must be >= 1")));
    }

    @Test
    void keyCellRowMustStayInBounds() {
        var t = doc.getPages().get(0).getTables().get(0);
        t.getKeyCells().get(0).setRow(999);
        var result = GoldenValidator.validate(doc);
        assertFalse(result.isValid());
        assertTrue(result.errors().stream().anyMatch(e -> e.contains("keyCells") && e.contains("row")));
    }

    @Test
    void keyCellColMustStayInBounds() {
        var t = doc.getPages().get(0).getTables().get(0);
        t.getKeyCells().get(0).setCol(999);
        var result = GoldenValidator.validate(doc);
        assertFalse(result.isValid());
        assertTrue(result.errors().stream().anyMatch(e -> e.contains("keyCells") && e.contains("col")));
    }

    @Test
    void mustNotContainRequiresReason() {
        var page = doc.getPages().get(0);
        var anchors = page.getTextAnchors();
        anchors.add(createAnchor("must_not_contain", "第X页", 1, null));
        var result = GoldenValidator.validate(doc);
        assertFalse(result.isValid());
        assertTrue(result.errors().stream().anyMatch(e -> e.contains("reason")));
    }

    @Test
    void mustContainDoesNotRequireReason() {
        var page = doc.getPages().get(0);
        page.getTextAnchors().add(createAnchor("must_contain", "某内容", 1, null));
        var result = GoldenValidator.validate(doc);
        assertTrue(result.isValid(), "must_contain without reason should be OK");
    }

    @Test
    void duplicateTableIdShouldFail() {
        var page = doc.getPages().get(0);
        var t = page.getTables().get(0);
        var dup = new GoldenDocument.TableAnnotation();
        dup.setTableId(t.getTableId());
        dup.setRows(1);
        dup.setCols(1);
        page.getTables().add(dup);
        var result = GoldenValidator.validate(doc);
        assertFalse(result.isValid());
        assertTrue(result.errors().stream().anyMatch(e -> e.contains("duplicate tableId on same page")));
    }

    @Test
    void sameTableIdAcrossPagesShouldPassForCrossPageTables() {
        var firstPageTable = doc.getPages().get(0).getTables().get(0);
        doc.getPages().get(1).getTables().get(0).setTableId(firstPageTable.getTableId());
        var result = GoldenValidator.validate(doc);
        assertTrue(result.isValid(), "cross-page table may reuse the same tableId, errors: " + result.errors());
    }

    @Test
    void tableRowsMustBePositive() {
        var t = doc.getPages().get(0).getTables().get(0);
        t.setRows(0);
        var result = GoldenValidator.validate(doc);
        assertFalse(result.isValid());
        assertTrue(result.errors().stream().anyMatch(e -> e.contains("rows must be >= 1")));
    }

    @Test
    void tableColsMustBePositive() {
        var t = doc.getPages().get(0).getTables().get(0);
        t.setCols(0);
        var result = GoldenValidator.validate(doc);
        assertFalse(result.isValid());
        assertTrue(result.errors().stream().anyMatch(e -> e.contains("cols must be >= 1")));
    }

    @Test
    void difficultyMustNotBeEmpty() {
        doc.setDifficulty(List.of());
        var result = GoldenValidator.validate(doc);
        assertFalse(result.isValid());
        assertTrue(result.errors().stream().anyMatch(e -> e.contains("difficulty")));
    }

    @Test
    void docLevelMustNotBeNull() {
        doc.setDocLevel(null);
        var result = GoldenValidator.validate(doc);
        assertFalse(result.isValid());
        assertTrue(result.errors().stream().anyMatch(e -> e.contains("docLevel")));
    }

    @Test
    void nullDocumentShouldFail() {
        var result = GoldenValidator.validate(null);
        assertFalse(result.isValid());
        assertTrue(result.errors().stream().anyMatch(e -> e.contains("null")));
    }

    private static GoldenDocument.TextAnchor createAnchor(String type, String value, int page, String reason) {
        var a = new GoldenDocument.TextAnchor();
        a.setType(type);
        a.setValue(value);
        a.setPage(page);
        a.setReason(reason);
        return a;
    }
}
