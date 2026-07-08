package com.winning.ihs.agentrt.rag.golden;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;
import static com.winning.ihs.agentrt.rag.golden.ScoringUtils.*;

class ScoringUtilsTest {

    @Test
    void normalizeTextTrimsAndCollapses() {
        assertEquals("hello world", normalizeText("  hello   world  "));
    }

    @Test
    void normalizeTextStripsMarkdownDecoration() {
        assertEquals("bold text", normalizeText("**bold text**"));
        assertEquals("heading", normalizeText("## heading"));
    }

    @Test
    void normalizeTextKeepsMarkdownLinkText() {
        assertEquals("检验报告", normalizeText("[检验报告](https://example.com/report)"));
    }

    @Test
    void normalizeTextDoesNotTreatBrokenBracketAcrossAnchorsAsMarkdownLink() {
        String text = "42 U.S.C. B53[i](3].\nPurpose(s)";
        assertTrue(normalizeText(text).contains("B53[i](3]. Purpose(s)"));
    }

    @Test
    void normalizeTextFullwidthToHalfwidth() {
        assertEquals("ABC,", normalizeText("ＡＢＣ，"));
    }

    @Test
    void normalizeNullReturnsEmpty() {
        assertEquals("", normalizeText(null));
    }

    @Test
    void normalizeEmptyReturnsEmpty() {
        assertEquals("", normalizeText(""));
    }

    @Test
    void levenshteinIdentical() {
        assertEquals(0, levenshtein("hello", "hello"));
    }

    @Test
    void levenshteinOneInsert() {
        assertEquals(1, levenshtein("hello", "helloo"));
    }

    @Test
    void levenshteinOneSubstitute() {
        assertEquals(1, levenshtein("hello", "hallo"));
    }

    @Test
    void levenshteinEmptyVsNonEmpty() {
        assertEquals(5, levenshtein("", "hello"));
    }

    @Test
    void levenshteinBothNull() {
        assertEquals(0, levenshtein(null, null));
    }

    @Test
    void levenshteinOneNull() {
        assertEquals(3, levenshtein(null, "abc"));
        assertEquals(3, levenshtein("abc", null));
    }

    @ParameterizedTest
    @CsvSource({
        "hello, hello, 1.0",
        "hello, hallo, 0.8",
        "abc, '', 0.0",
        "test, testing, 0.5714285714285714",
        "'', '', 1.0",
        ", , 1.0",
        "  hello  , hello, 1.0",
        "**bold**, bold, 1.0"
    })
    void nedBasicCases(String pred, String gt, double expected) {
        assertEquals(expected, ned(pred, gt), 1e-9);
    }

    @Test
    void nedNullInputs() {
        assertEquals(1.0, ned(null, null), 1e-9);
        assertEquals(0.0, ned(null, "abc"), 1e-9);
    }

    @Test
    void nedNormalizesBeforeComparison() {
        assertEquals(1.0, ned("**hello**", "hello"), 1e-9);
        assertEquals(1.0, ned("ＡＢＣ", "ABC"), 1e-9);
    }
}
