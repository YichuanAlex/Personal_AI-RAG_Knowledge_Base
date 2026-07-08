package com.winning.ihs.agentic.modules.debug;

import com.winning.ihs.agentrt.rag.golden.ParseGateThresholds;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentic.common.response.ApiResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Slf4j
@RestController
@RequestMapping("/api/rag-debug")
public class RagDebugController {

    private static final ObjectMapper mapper = new ObjectMapper();

    @Value("${agentic.rag-debug.benchmark-report-dir:}")
    private String benchmarkReportDir;

    @GetMapping("/parser/benchmark")
    public ApiResponse<Map<String, Object>> parserBenchmark(
            @RequestParam(required = false) String parserName) {
        try {
            Path reportDir = resolveReportDir();
            if (reportDir == null || !Files.isDirectory(reportDir)) {
                return ApiResponse.ok(emptyResult("报告目录不存在"));
            }

            List<Path> parserDirs;
            if (parserName != null && !parserName.isBlank()) {
                Path dir = reportDir.resolve(parserName);
                parserDirs = Files.isDirectory(dir) ? List.of(dir) : List.of();
            } else {
                try (Stream<Path> stream = Files.list(reportDir)) {
                    parserDirs = stream
                            .filter(Files::isDirectory)
                            .sorted(Comparator.<Path, Long>comparing(p -> p.toFile().lastModified()).reversed())
                            .collect(Collectors.toList());
                }
            }

            if (parserDirs.isEmpty()) {
                return ApiResponse.ok(emptyResult("未找到 parser 目录"));
            }

            Path summaryFile = parserDirs.get(0).resolve("summary.json");
            if (!Files.exists(summaryFile)) {
                return ApiResponse.ok(emptyResult("summary.json 不存在"));
            }

            String json = Files.readString(summaryFile);
            Map<String, Object> summary = mapper.readValue(json, Map.class);

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("parserName", summary.get("parserName"));
            result.put("parserVersion", summary.get("parserVersion"));
            result.put("scoredAt", summary.get("scoredAt"));

            String overallGate = summary.get("overallGate") != null
                    ? summary.get("overallGate").toString() : null;
            result.put("overallGate", overallGate);

            @SuppressWarnings("unchecked")
            Map<String, Object> rawSummary = (Map<String, Object>) summary.get("summary");
            if (rawSummary == null) rawSummary = Map.of();

            result.put("metrics", buildMetrics(rawSummary));
            result.put("allMetrics", rawSummary);
            result.put("thresholds", thresholdMap());

            int totalDocs = toInt(summary.get("totalDocs"));
            @SuppressWarnings("unchecked")
            List<String> failingDocs = summary.get("failingDocs") instanceof List
                    ? (List<String>) summary.get("failingDocs")
                    : List.of();
            result.put("failingDocs", failingDocs);
            result.put("passedDocs", totalDocs - failingDocs.size());
            result.put("totalDocs", totalDocs);

            return ApiResponse.ok(result);
        } catch (Exception e) {
            log.error("Failed to read benchmark report", e);
            return ApiResponse.ok(emptyResult("读取失败: " + e.getMessage()));
        }
    }

    private Map<String, Object> buildMetrics(Map<String, Object> rawSummary) {
        Map<String, Object> metrics = new LinkedHashMap<>();
        metrics.put("anchor_hit_rate", metricEntry(rawSummary, "anchor_hit_rate", ParseGateThresholds.ANCHOR_HIT_RATE_MIN));
        metrics.put("reading_order_NED", metricEntry(rawSummary, "reading_order_NED", ParseGateThresholds.READING_ORDER_NED_MIN));
        metrics.put("table_TEDS", metricEntry(rawSummary, "table_TEDS", ParseGateThresholds.TABLE_TEDS_MIN));
        metrics.put("table_TEDS_S", metricEntry(rawSummary, "table_TEDS_S", ParseGateThresholds.TABLE_TEDS_S_MIN));
        return metrics;
    }

    private static Map<String, Object> metricEntry(Map<String, Object> raw, String key, double threshold) {
        double value = toDouble(raw.get(key));
        return Map.of("value", value, "threshold", threshold, "passed", value >= threshold);
    }

    private Path resolveReportDir() {
        if (benchmarkReportDir != null && !benchmarkReportDir.isBlank()) {
            return Paths.get(benchmarkReportDir);
        }
        String userDir = System.getProperty("user.dir");
        Path projectRoot = Paths.get(userDir).getParent();
        if (projectRoot == null) return null;
        return projectRoot.resolve("agentrt-rag").resolve("target").resolve("parse-golden-report");
    }

    private static Map<String, Object> emptyResult(String reason) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("overallGate", null);
        r.put("metrics", null);
        r.put("allMetrics", null);
        r.put("thresholds", thresholdMap());
        r.put("passedDocs", 0);
        r.put("totalDocs", 0);
        r.put("failingDocs", List.of());
        r.put("parserName", null);
        r.put("parserVersion", null);
        r.put("scoredAt", null);
        r.put("_reason", reason);
        return r;
    }

    private static Map<String, Double> thresholdMap() {
        Map<String, Double> t = new LinkedHashMap<>();
        t.put("parse_success_rate", ParseGateThresholds.PARSE_SUCCESS_RATE_MIN);
        t.put("parser_error_visible_rate", ParseGateThresholds.PARSER_ERROR_VISIBLE_RATE_MIN);
        t.put("region_recall", ParseGateThresholds.REGION_RECALL_MIN);
        t.put("page_metadata_coverage", ParseGateThresholds.PAGE_METADATA_COVERAGE_MIN);
        t.put("anchor_hit_rate", ParseGateThresholds.ANCHOR_HIT_RATE_MIN);
        t.put("reading_order_NED", ParseGateThresholds.READING_ORDER_NED_MIN);
        t.put("garbled_ratio", ParseGateThresholds.GARBLED_RATIO_MAX);
        t.put("table_TEDS", ParseGateThresholds.TABLE_TEDS_MIN);
        t.put("table_TEDS_S", ParseGateThresholds.TABLE_TEDS_S_MIN);
        t.put("dropped_region_count", (double) ParseGateThresholds.DROPPED_REGION_COUNT_MAX);
        return t;
    }

    private static int toInt(Object v) {
        if (v instanceof Number n) return n.intValue();
        return 0;
    }

    private static double toDouble(Object v) {
        if (v instanceof Number n) return n.doubleValue();
        if (v instanceof String s) {
            try { return Double.parseDouble(s); } catch (Exception e) { return 0.0; }
        }
        return 0.0;
    }
}