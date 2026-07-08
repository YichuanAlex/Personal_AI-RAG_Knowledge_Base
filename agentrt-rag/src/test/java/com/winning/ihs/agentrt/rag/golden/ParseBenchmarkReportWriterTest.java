package com.winning.ihs.agentrt.rag.golden;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ParseBenchmarkReportWriterTest {

    @TempDir
    Path tempDir;

    @Test
    void writesDocumentReportAndSummary() throws Exception {
        ParseBenchmarkReportWriter writer = new ParseBenchmarkReportWriter("run-1");
        ParseScoreResult result = result("doc-1", ParseScoreResult.GateStatus.PASS);

        writer.writeDocumentReport(tempDir, "parser", result);
        var summary = writer.writeSummary(tempDir, "parser", "1", List.of(result));

        assertTrue(Files.exists(tempDir.resolve("run-1/parser/doc-1.json")));
        assertTrue(Files.exists(tempDir.resolve("run-1/parser/summary.json")));
        assertEquals("run-1", summary.runId());
        assertEquals(ParseScoreResult.GateStatus.PASS, summary.overallGate());
        assertEquals(1, summary.totalDocs());
        assertEquals(1.0, summary.summary().get("anchor_hit_rate"), 1e-9);
    }

    @Test
    void summaryFailsWhenAnyDocFails() {
        ParseBenchmarkReportWriter writer = new ParseBenchmarkReportWriter("run-2");
        var summary = writer.summarize("parser", "1", List.of(
                result("pass", ParseScoreResult.GateStatus.PASS),
                result("fail", ParseScoreResult.GateStatus.FAIL)));

        assertEquals(ParseScoreResult.GateStatus.FAIL, summary.overallGate());
        assertEquals(List.of("fail"), summary.failingDocs());
    }

    private static ParseScoreResult result(String docId, ParseScoreResult.GateStatus status) {
        return new ParseScoreResult(docId, true, 1.0, 1.0, 1.0, 1.0,
                1.0, 1.0, 0.0, null, null, 0, List.of(), status,
                status == ParseScoreResult.GateStatus.PASS ? List.of() : List.of("anchor_hit_rate"));
    }
}
