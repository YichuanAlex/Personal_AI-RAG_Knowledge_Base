package com.winning.ihs.agentrt.rag.golden;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TableTedsScorerTest {

    @Test
    void selfMatchReturnsOne() {
        String html = "<table><tr><td>项目</td><td>结果</td></tr></table>";

        assertEquals(1.0, TableTedsScorer.computeTeds(html, html), 1e-9);
        assertEquals(1.0, TableTedsScorer.computeTedsS(html, html), 1e-9);
    }

    @Test
    void structureOnlyIgnoresText() {
        String a = "<table><tr><td>项目</td><td>结果</td></tr></table>";
        String b = "<table><tr><td>A</td><td>B</td></tr></table>";

        assertTrue(TableTedsScorer.computeTeds(a, b) < 1.0);
        assertEquals(1.0, TableTedsScorer.computeTedsS(a, b), 1e-9);
    }

    @Test
    void missingColumnLowersScore() {
        String golden = "<table><tr><td>项目</td><td>结果</td></tr></table>";
        String predicted = "<table><tr><td>项目</td></tr></table>";

        assertTrue(TableTedsScorer.computeTeds(predicted, golden) < 1.0);
        assertTrue(TableTedsScorer.computeTedsS(predicted, golden) < 1.0);
    }

    @Test
    void emptyHtmlScoresZeroAgainstTable() {
        String golden = "<table><tr><td>项目</td></tr></table>";

        assertEquals(0.0, TableTedsScorer.computeTeds("", golden), 1e-9);
    }
}
