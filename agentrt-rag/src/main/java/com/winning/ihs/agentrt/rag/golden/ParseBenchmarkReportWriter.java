package com.winning.ihs.agentrt.rag.golden;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class ParseBenchmarkReportWriter {
    private static final ObjectMapper mapper = new ObjectMapper();
    private static final DateTimeFormatter RUN_ID_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
            .withZone(ZoneOffset.UTC);

    private final String runId;

    public ParseBenchmarkReportWriter() {
        this(System.getenv("OCR_RUN_ID") != null ? System.getenv("OCR_RUN_ID") : RUN_ID_FORMAT.format(Instant.now()));
    }

    public ParseBenchmarkReportWriter(String runId) {
        this.runId = Objects.requireNonNull(runId);
    }

    public String runId() {
        return runId;
    }

    public Path resolveRunReportDir(Path reportDir) {
        return reportDir.resolve(runId);
    }

    public void writeDocumentReport(Path reportDir, String parserName, ParseScoreResult result) throws IOException {
        Path parserDir = resolveRunReportDir(reportDir).resolve(parserName);
        Files.createDirectories(parserDir);
        mapper.writerWithDefaultPrettyPrinter().writeValue(parserDir.resolve(result.docId() + ".json").toFile(), result);
    }

    public SummaryReport writeSummary(Path reportDir, String parserName, String parserVersion,
                                       List<ParseScoreResult> results) throws IOException {
        SummaryReport summary = summarize(parserName, parserVersion, results);
        Path parserDir = resolveRunReportDir(reportDir).resolve(parserName);
        Files.createDirectories(parserDir);
        mapper.writerWithDefaultPrettyPrinter().writeValue(parserDir.resolve("summary.json").toFile(), summary);
        return summary;
    }

    public SummaryReport summarize(String parserName, String parserVersion, List<ParseScoreResult> results) {
        List<ParseScoreResult> safeResults = results != null ? results : List.of();
        Map<String, Double> metrics = new LinkedHashMap<>();
        metrics.put("parse_success_rate", avg(safeResults, ParseScoreResult::parseSuccessRate));
        metrics.put("parser_error_visible_rate", avg(safeResults, ParseScoreResult::parserErrorVisibleRate));
        metrics.put("region_recall", avg(safeResults, ParseScoreResult::regionRecall));
        metrics.put("page_metadata_coverage", avg(safeResults, ParseScoreResult::pageMetadataCoverage));
        metrics.put("anchor_hit_rate", avg(safeResults, ParseScoreResult::anchorHitRate));
        metrics.put("reading_order_NED", avg(safeResults, ParseScoreResult::readingOrderNed));
        metrics.put("garbled_ratio", avg(safeResults, ParseScoreResult::garbledRatio));
        metrics.put("table_TEDS", avgNullable(safeResults, ParseScoreResult::tableTeds));
        metrics.put("table_TEDS_S", avgNullable(safeResults, ParseScoreResult::tableTedsS));
        metrics.put("dropped_region_count", avg(safeResults, r -> (double) r.droppedRegionCount()));

        List<String> failingDocs = safeResults.stream()
                .filter(r -> r.gateStatus() == ParseScoreResult.GateStatus.FAIL)
                .map(ParseScoreResult::docId)
                .toList();
        ParseScoreResult.GateStatus overall = failingDocs.isEmpty()
                ? ParseScoreResult.GateStatus.PASS
                : ParseScoreResult.GateStatus.FAIL;
        return new SummaryReport(runId, parserName, parserVersion, Instant.now().toString(), safeResults.size(),
                metrics, overall, failingDocs);
    }

    private static double avg(List<ParseScoreResult> results, Metric metric) {
        if (results == null || results.isEmpty()) return 0.0;
        return results.stream().mapToDouble(metric::get).average().orElse(0.0);
    }

    private static double avgNullable(List<ParseScoreResult> results, NullableMetric metric) {
        if (results == null || results.isEmpty()) return 0.0;
        return results.stream()
                .map(metric::get)
                .filter(Objects::nonNull)
                .mapToDouble(Double::doubleValue)
                .average()
                .orElse(0.0);
    }

    private interface Metric { double get(ParseScoreResult result); }
    private interface NullableMetric { Double get(ParseScoreResult result); }

    public record SummaryReport(
            String runId,
            String parserName,
            String parserVersion,
            String scoredAt,
            int totalDocs,
            Map<String, Double> summary,
            ParseScoreResult.GateStatus overallGate,
            List<String> failingDocs
    ) {}
}
