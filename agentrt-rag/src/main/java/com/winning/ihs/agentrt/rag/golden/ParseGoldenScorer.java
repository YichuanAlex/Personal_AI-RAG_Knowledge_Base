package com.winning.ihs.agentrt.rag.golden;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.winning.ihs.agentrt.rag.golden.GoldenDocument.PageAnnotation;
import com.winning.ihs.agentrt.rag.golden.GoldenDocument.TextAnchor;
import com.winning.ihs.agentrt.rag.golden.GoldenDocument.RegionCounts;
import com.winning.ihs.agentrt.rag.golden.PredictedDocument.PredictedPage;

public class ParseGoldenScorer {

    public ParseScoreResult score(GoldenDocument golden, PredictedDocument prediction) {
        List<String> warnings = new ArrayList<>();
        List<String> failingThresholds = new ArrayList<>();

        if (!golden.getDocId().equals(prediction.docId())) {
            warnings.add("docId mismatch: golden=" + golden.getDocId()
                    + " prediction=" + prediction.docId());
        }

        double parseSuccessRate = prediction.parseSuccess() ? 1.0 : 0.0;
        double errorVisibleRate = calcErrorVisibleRate(prediction);

        double regionRecall = calcRegionRecall(golden, prediction);
        double pageMetadataCoverage = calcPageMetadataCoverage(prediction);
        double anchorHitRate = calcAnchorHitRate(golden, prediction, warnings);
        double readingOrderNed = calcReadingOrderNed(golden, prediction);
        double garbledRatio = calcGarbledRatio(prediction);
        Double tableTeds = calcTableTeds(golden, prediction, false, warnings);
        Double tableTedsS = calcTableTeds(golden, prediction, true, warnings);
        int droppedRegionCount = calcDroppedRegionCount(prediction);

        if (parseSuccessRate < ParseGateThresholds.PARSE_SUCCESS_RATE_MIN)
            failingThresholds.add("parse_success_rate");
        if (errorVisibleRate < ParseGateThresholds.PARSER_ERROR_VISIBLE_RATE_MIN)
            failingThresholds.add("parser_error_visible_rate");
        if (regionRecall < ParseGateThresholds.REGION_RECALL_MIN)
            failingThresholds.add("region_recall");
        if (pageMetadataCoverage < ParseGateThresholds.PAGE_METADATA_COVERAGE_MIN)
            failingThresholds.add("page_metadata_coverage");
        if (anchorHitRate < ParseGateThresholds.ANCHOR_HIT_RATE_MIN)
            failingThresholds.add("anchor_hit_rate");
        if (garbledRatio > ParseGateThresholds.GARBLED_RATIO_MAX)
            failingThresholds.add("garbled_ratio");
        if (tableTeds != null && tableTeds < ParseGateThresholds.TABLE_TEDS_MIN)
            failingThresholds.add("table_TEDS");
        if (tableTedsS != null && tableTedsS < ParseGateThresholds.TABLE_TEDS_S_MIN)
            failingThresholds.add("table_TEDS_S");
        if (readingOrderNed < ParseGateThresholds.READING_ORDER_NED_MIN)
            failingThresholds.add("reading_order_NED");
        if (droppedRegionCount > ParseGateThresholds.DROPPED_REGION_COUNT_MAX)
            failingThresholds.add("dropped_region_count");

        ParseScoreResult.GateStatus gateStatus = failingThresholds.isEmpty()
                ? ParseScoreResult.GateStatus.PASS
                : ParseScoreResult.GateStatus.FAIL;

        return new ParseScoreResult(
                golden.getDocId(),
                prediction.parseSuccess(),
                parseSuccessRate,
                errorVisibleRate,
                regionRecall,
                pageMetadataCoverage,
                anchorHitRate,
                readingOrderNed,
                garbledRatio,
                tableTeds,
                tableTedsS,
                droppedRegionCount,
                warnings,
                gateStatus,
                failingThresholds
        );
    }

    static double calcErrorVisibleRate(PredictedDocument pred) {
        if (pred.parseSuccess()) return 1.0;
        String msg = pred.errorMessage();
        return (msg != null && !msg.isBlank()) ? 1.0 : 0.0;
    }

    static double calcRegionRecall(GoldenDocument golden, PredictedDocument pred) {
        int goldenTotal = golden.getPages().stream()
                .mapToInt(p -> {
                    RegionCounts r = p.getRegions();
                    if (r == null) return 0;
                    return r.getTitle() + r.getText() + r.getTable()
                         + r.getFigure() + r.getFormula();
                })
                .sum();

        int detectedTotal = pred.pages().stream()
                .mapToInt(PredictedPage::totalBlocks)
                .sum();

        if (goldenTotal == 0) return 1.0;
        return Math.min(1.0, (double) detectedTotal / goldenTotal);
    }

    static double calcPageMetadataCoverage(PredictedDocument pred) {
        int totalBlocks = 0;
        int blocksWithMetadata = 0;
        for (PredictedPage p : pred.pages()) {
            totalBlocks += p.totalBlocks();
            if (p.hasPageNumberMetadata()) {
                blocksWithMetadata += p.totalBlocks();
            }
        }
        if (totalBlocks == 0) return 1.0;
        return (double) blocksWithMetadata / totalBlocks;
    }

    static double calcAnchorHitRate(GoldenDocument golden, PredictedDocument pred, List<String> warnings) {
        Map<Integer, PredictedPage> pageMap = pred.pages().stream()
                .collect(Collectors.toMap(PredictedPage::page, p -> p));

        int hitCount = 0;
        int totalAnchors = 0;

        for (PageAnnotation gp : golden.getPages()) {
            List<TextAnchor> anchors = gp.getTextAnchors();
            if (anchors == null) continue;

            for (TextAnchor a : anchors) {
                if (!"must_contain".equals(a.getType())) continue;
                totalAnchors++;

                PredictedPage pp = pageMap.get(gp.getPage());
                if (pp == null) continue;

                String normalizedAnchor = normalizeAnchor(a.getValue());
                String normalizedText = ScoringUtils.normalizeText(pp.extractedText());
                if (containsAnchor(normalizedText, normalizedAnchor)) {
                    hitCount++;
                }
            }

            for (TextAnchor a : anchors) {
                if (!"must_not_contain".equals(a.getType())) continue;

                PredictedPage pp = pageMap.get(gp.getPage());
                if (pp == null) continue;

                String normalizedAnchor = normalizeAnchor(a.getValue());
                String normalizedText = ScoringUtils.normalizeText(pp.extractedText());
                if (containsAnchor(normalizedText, normalizedAnchor)) {
                    warnings.add("must_not_anchor '" + a.getValue() + "' found on page "
                            + gp.getPage() + ": " + a.getReason());
                }
            }
        }

        if (totalAnchors == 0) return 1.0;
        return (double) hitCount / totalAnchors;
    }

    private static boolean containsAnchor(String normalizedText, String normalizedAnchor) {
        if (normalizedText.contains(normalizedAnchor)) return true;
        return compactMathText(normalizedText).contains(compactMathText(normalizedAnchor));
    }

    private static String compactMathText(String value) {
        if (value == null) return "";
        return value
                .replaceAll("[\\\\{}_$\\s]", "")
                .replaceAll("(?i)operatorname", "")
                .replaceAll("(?i)mathbb", "")
                .toLowerCase();
    }

    private static String normalizeAnchor(String value) {
        String normalized = ScoringUtils.normalizeText(value == null ? null : value
                .replace("\\n", " ")
                .replace("\\t", " "));
        while (normalized.length() > 1 && (normalized.startsWith("\"") || normalized.startsWith("'"))) {
            normalized = normalized.substring(1).trim();
        }
        while (normalized.length() > 1 && (normalized.endsWith("\"") || normalized.endsWith("'"))) {
            normalized = normalized.substring(0, normalized.length() - 1).trim();
        }
        return normalized;
    }

    static double calcReadingOrderNed(GoldenDocument golden, PredictedDocument pred) {
        Map<Integer, PredictedPage> pageMap = pred.pages().stream()
                .collect(Collectors.toMap(PredictedPage::page, p -> p));

        double nedSum = 0.0;
        int comparedPages = 0;

        for (PageAnnotation gp : golden.getPages()) {
            List<String> goldenOrder = gp.getReadingOrder();
            if (goldenOrder == null || goldenOrder.isEmpty()) continue;

            PredictedPage pp = pageMap.get(gp.getPage());
            List<String> predOrder = (pp != null) ? pp.readingOrderLabels() : null;
            if (predOrder == null || predOrder.isEmpty()) {
                nedSum += 0.0;
                comparedPages++;
                continue;
            }

            double pageNed = ScoringUtils.ned(
                    String.join(",", goldenOrder),
                    String.join(",", predOrder));
            nedSum += pageNed;
            comparedPages++;
        }

        if (comparedPages == 0) return 1.0;
        return nedSum / comparedPages;
    }

    static double calcGarbledRatio(PredictedDocument pred) {
        int totalGarbled = pred.pages().stream()
                .mapToInt(PredictedPage::garbledBlockCount)
                .sum();
        int totalBlocks = pred.pages().stream()
                .mapToInt(PredictedPage::totalBlocks)
                .sum();
        if (totalBlocks == 0) return 0.0;
        return Math.min(1.0, (double) totalGarbled / totalBlocks);
    }

    static Double calcTableTeds(GoldenDocument golden, PredictedDocument pred, boolean structureOnly,
                                 List<String> warnings) {
        Map<Integer, PredictedPage> pageMap = pred.pages().stream()
                .collect(Collectors.toMap(PredictedPage::page, p -> p));
        List<TablePair> pairs = new ArrayList<>();
        for (PageAnnotation page : golden.getPages()) {
            if (page.getTables() == null) continue;
            List<GoldenDocument.TableAnnotation> goldenTables = page.getTables().stream()
                    .filter(t -> t.getHtml() != null && !t.getHtml().isBlank())
                    .collect(Collectors.toList());
            if (goldenTables.isEmpty()) continue;
            PredictedPage pp = pageMap.get(page.getPage());
            List<PredictedDocument.PredictedTable> predictedTables = (pp != null) ? pp.tables() : List.of();
            if (goldenTables.size() != predictedTables.size()) {
                warnings.add("table count mismatch on page " + page.getPage()
                        + ": golden=" + goldenTables.size() + " predicted=" + predictedTables.size());
            }
            int n = Math.min(goldenTables.size(), predictedTables.size());
            for (int i = 0; i < n; i++) {
                pairs.add(new TablePair(goldenTables.get(i).getHtml(), predictedTables.get(i).html()));
            }
        }
        if (pairs.isEmpty()) return null;
        return pairs.stream()
                .mapToDouble(p -> structureOnly
                        ? TableTedsScorer.computeTedsS(p.predictedHtml(), p.goldenHtml())
                        : TableTedsScorer.computeTeds(p.predictedHtml(), p.goldenHtml()))
                .average()
                .orElse(0.0);
    }

    static int calcDroppedRegionCount(PredictedDocument pred) {
        return pred.pages().stream()
                .mapToInt(PredictedPage::droppedRegionCount)
                .sum();
    }

    private record TablePair(String goldenHtml, String predictedHtml) {}
}
