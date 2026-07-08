package com.winning.ihs.agentrt.rag.eval;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.winning.ihs.agentrt.rag.golden.GoldenDocument;
import com.winning.ihs.agentrt.rag.golden.GoldenDocument.PageAnnotation;
import com.winning.ihs.agentrt.rag.golden.GoldenDocument.TextAnchor;
import com.winning.ihs.agentrt.rag.golden.ParseBenchmarkReportWriter;
import com.winning.ihs.agentrt.rag.golden.ParseGoldenScorer;
import com.winning.ihs.agentrt.rag.golden.ParseScoreResult;
import com.winning.ihs.agentrt.rag.golden.ParsedArtifactPredictionMapper;
import com.winning.ihs.agentrt.rag.golden.PredictedDocument;
import com.winning.ihs.agentrt.rag.golden.ScoringUtils;
import com.winning.ihs.agentrt.rag.ingest.PaddleOcrVlEngine;
import com.winning.ihs.agentrt.rag.spi.ParsedArtifact;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class OmniDocBenchParserBenchmarkTest {
    private static final ObjectMapper mapper = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT);

    @Test
    void runPaddleOcrVlOnOmniDocBenchImagesWhenConfigured() throws Exception {
        String goldenDirProp = System.getProperty("omnidocbench.goldenDir");
        String assetDirProp = System.getProperty("omnidocbench.assetDir");
        String reportDirProp = System.getProperty("omnidocbench.reportDir", "target/parse-golden-report");
        String pipelineUrl = System.getProperty("paddleocrvl.url", "http://127.0.0.1:8128");
        int limit = Integer.parseInt(System.getProperty("omnidocbench.limit", "45"));
        int timeoutSeconds = Integer.parseInt(System.getProperty("paddleocrvl.timeoutSeconds", "300"));
        int maxPages = Integer.parseInt(System.getProperty("omnidocbench.maxPages", String.valueOf(Integer.MAX_VALUE)));
        int parallelism = Integer.parseInt(System.getProperty("omnidocbench.parallelism",
                System.getProperty("OCR_LLAMA_PARALLEL", "3")));
        boolean stratified = Boolean.parseBoolean(System.getProperty("omnidocbench.stratified", "false"));
        assumeTrue(goldenDirProp != null && assetDirProp != null,
                "set -Domnidocbench.goldenDir and -Domnidocbench.assetDir to run real parser benchmark");

        Path goldenDir = Path.of(goldenDirProp);
        Path assetDir = Path.of(assetDirProp);
        assumeTrue(Files.isDirectory(goldenDir), "missing golden dir: " + goldenDir);
        assumeTrue(Files.isDirectory(assetDir), "missing asset dir: " + assetDir);

        PaddleOcrVlEngine engine = new PaddleOcrVlEngine(pipelineUrl, timeoutSeconds, maxPages);
        assumeTrue(engine.isAvailable(), "PaddleOCR-VL pipeline unavailable: " + pipelineUrl);

        ParseGoldenScorer scorer = new ParseGoldenScorer();
        ParseBenchmarkReportWriter writer = new ParseBenchmarkReportWriter();
        Path reportDir = Path.of(reportDirProp);
        Path runReportDir = writer.resolveRunReportDir(reportDir);
        List<ParseScoreResult> results = Collections.synchronizedList(new ArrayList<>());
        Map<String, List<ParseScoreResult>> byCategory = Collections.synchronizedMap(new LinkedHashMap<>());
        List<DocDebug> debugInfos = Collections.synchronizedList(new ArrayList<>());

        // --- stratified sampling or sequential ---
        List<Path> selectedGoldenPaths;
        if (stratified) {
            selectedGoldenPaths = doStratifiedSample(goldenDir, limit);
            System.out.println("=== Stratified sampling selected " + selectedGoldenPaths.size() + " docs ===");
            Map<String, Integer> catCount = new LinkedHashMap<>();
            for (Path p : selectedGoldenPaths) {
                GoldenDocument g = mapper.readValue(p.toFile(), GoldenDocument.class);
                String cat = g.getDocType() != null ? g.getDocType() : "unknown";
                catCount.merge(cat, 1, Integer::sum);
            }
            catCount.forEach((cat, cnt) -> System.out.println("  " + cat + ": " + cnt));
        } else {
            try (var stream = Files.list(goldenDir)) {
                selectedGoldenPaths = stream.filter(p -> p.toString().endsWith(".json")).sorted().toList();
            }
            if (selectedGoldenPaths.size() > limit) {
                selectedGoldenPaths = selectedGoldenPaths.subList(0, limit);
            }
        }

        Path debugDir = runReportDir.resolve(engine.name()).resolve("_debug");
        Files.createDirectories(debugDir);

        long startWall = System.currentTimeMillis();
        ExecutorService executor = Executors.newFixedThreadPool(parallelism);
        List<CompletableFuture<Optional<ParseScoreResult>>> futures = new ArrayList<>();

        for (Path goldenPath : selectedGoldenPaths) {
            futures.add(CompletableFuture.supplyAsync(() -> {
                try {
                    GoldenDocument golden = mapper.readValue(goldenPath.toFile(), GoldenDocument.class);
                    String imageName = golden.getSourcePath().substring(golden.getSourcePath().indexOf(':') + 1);
                    Path image = assetDir.resolve(imageName);
                    if (!Files.exists(image)) {
                        System.out.println("SKIP (missing image): " + golden.getDocId());
                        return Optional.empty();
                    }
                    ParsedArtifact artifact = engine.parse(Files.readAllBytes(image),
                            image.getFileName().toString(), mime(image),
                            Map.of("docId", golden.getDocId()));
                    PredictedDocument prediction = ParsedArtifactPredictionMapper.from(artifact);
                    ParseScoreResult result = scorer.score(golden, prediction);

                    String category = golden.getDocType() != null ? golden.getDocType() : "unknown";
                    DocDebug debug = buildDebugInfo(golden, prediction);

                    Path docReportPath = runReportDir.resolve(engine.name())
                            .resolve(golden.getDocId() + ".json");
                    Files.createDirectories(docReportPath.getParent());
                    Map<String, Object> combined = new LinkedHashMap<>();
                    combined.put("docId", result.docId());
                    combined.put("category", category);
                    combined.put("language", golden.getLanguage() != null ? golden.getLanguage() : "unknown");
                    combined.put("parseSuccess", result.parseSuccess());
                    combined.put("anchorHitRate", result.anchorHitRate());
                    combined.put("readingOrderNed", result.readingOrderNed());
                    combined.put("tableTeds", result.tableTeds());
                    combined.put("tableTedsS", result.tableTedsS());
                    combined.put("regionRecall", result.regionRecall());
                    combined.put("gateStatus", result.gateStatus().name());
                    combined.put("unmatchedAnchorCount", debug.unmatchedAnchors().size());
                    combined.put("unmatchedAnchors", debug.unmatchedAnchors());
                    combined.put("readingOrderPages", debug.readingOrderComparison().size());
                    combined.put("readingOrderComparison", debug.readingOrderComparison());
                    mapper.writeValue(docReportPath.toFile(), combined);

                    // thread-safe collection: byCategory compound op needs lock
                    results.add(result);
                    debugInfos.add(debug);
                    synchronized (byCategory) {
                        byCategory.computeIfAbsent(category, k -> new ArrayList<>()).add(result);
                    }

                    return Optional.of(result);
                } catch (Exception e) {
                    System.err.println("ERROR " + goldenPath + ": " + e.getMessage());
                    return Optional.empty();
                }
            }, executor));
        }

        for (CompletableFuture<Optional<ParseScoreResult>> f : futures) {
            f.join();
        }
        executor.shutdown();
        executor.awaitTermination(5, TimeUnit.MINUTES);
        long elapsedWall = System.currentTimeMillis() - startWall;
        System.out.println("=== Wall-clock: " + elapsedWall + " ms (parallelism=" + parallelism
                + ", docs=" + results.size() + ") ===");

        assertFalse(results.isEmpty(), "no benchmark images matched golden sourcePath");
        writer.writeSummary(reportDir, engine.name(), engine.version(), results);

        // --- print grouped report ---
        printGroupedReport(results, byCategory, debugInfos, debugDir);
    }

    // =============================================================
    // Stratified sampling
    // =============================================================
    static List<Path> doStratifiedSample(Path goldenDir, int targetTotal) throws Exception {
        List<Path> allFiles;
        try (var stream = Files.list(goldenDir)) {
            allFiles = stream.filter(p -> p.toString().endsWith(".json")).sorted().collect(Collectors.toList());
        }

        // Read metadata for all files
        List<DocMeta> allDocs = new ArrayList<>();
        for (Path p : allFiles) {
            GoldenDocument g = mapper.readValue(p.toFile(), GoldenDocument.class);
            boolean hasTable = false;
            boolean hasFormula = false;
            for (PageAnnotation page : g.getPages()) {
                if (page.getRegions() != null && page.getRegions().getTable() > 0) hasTable = true;
                if (page.getRegions() != null && page.getRegions().getFormula() > 0) hasFormula = true;
                if (page.getFormulas() != null && !page.getFormulas().isEmpty()) hasFormula = true;
            }
            String lang = g.getLanguage() != null ? g.getLanguage() : "unknown";
            allDocs.add(new DocMeta(p, g.getDocType() != null ? g.getDocType() : "unknown", hasTable, hasFormula, lang));
        }

        // Group by docType
        Map<String, List<DocMeta>> byType = allDocs.stream()
                .collect(Collectors.groupingBy(d -> d.docType, LinkedHashMap::new, Collectors.toList()));

        int total = allDocs.size();
        // Proportional allocation, at least 1 per category
        Map<String, Integer> allocation = new LinkedHashMap<>();
        List<String> typeOrder = new ArrayList<>(byType.keySet());
        for (String dt : typeOrder) {
            int n = Math.max(1, (int) Math.round((double) targetTotal * byType.get(dt).size() / total));
            allocation.put(dt, n);
        }

        // Scale to targetTotal
        int allocated = allocation.values().stream().mapToInt(Integer::intValue).sum();
        if (allocated > targetTotal) {
            int excess = allocated - targetTotal;
            for (int i = typeOrder.size() - 1; excess > 0 && i >= 0; i--) {
                String k = typeOrder.get(i);
                if (allocation.get(k) > 1) {
                    allocation.put(k, allocation.get(k) - 1);
                    excess--;
                }
            }
        }

        // Forced minimum quotas
        Random rng = new Random(42);

        // Phase 1: pick docs for each category
        Set<String> selectedDocIds = new HashSet<>();
        List<Path> selected = new ArrayList<>();

        for (String dt : typeOrder) {
            int target = allocation.get(dt);
            List<DocMeta> pool = new ArrayList<>(byType.get(dt));
            Collections.shuffle(pool, rng);

            List<DocMeta> picked = new ArrayList<>();
            for (DocMeta d : pool) {
                if (picked.size() >= target) break;
                String id = d.docId();
                if (selectedDocIds.contains(id)) continue;
                picked.add(d);
                selectedDocIds.add(id);
            }

            // book-zh minimum >= 5
            if ("book".equals(dt)) {
                long zhCount = picked.stream().filter(d -> "zh".equals(d.language)).count();
                if (zhCount < 5) {
                    List<DocMeta> enPicked = picked.stream().filter(d -> "en".equals(d.language))
                            .collect(Collectors.toList());
                    List<DocMeta> zhNotPicked = pool.stream()
                            .filter(d -> "zh".equals(d.language) && !selectedDocIds.contains(d.docId()))
                            .collect(Collectors.toList());
                    Collections.shuffle(zhNotPicked, rng);
                    int need = Math.min(5 - (int) zhCount, Math.min(enPicked.size(), zhNotPicked.size()));
                    for (int i = 0; i < need; i++) {
                        DocMeta swapOut = enPicked.get(i);
                        DocMeta swapIn = zhNotPicked.get(i);
                        picked.remove(swapOut);
                        selectedDocIds.remove(swapOut.docId());
                        picked.add(swapIn);
                        selectedDocIds.add(swapIn.docId());
                    }
                }
            }

            for (DocMeta d : picked) {
                selected.add(d.path);
            }
        }

        // Phase 2: enforce table >= 8, formula >= 8
        Map<String, DocMeta> remaining = new LinkedHashMap<>();
        for (DocMeta d : allDocs) {
            if (!selectedDocIds.contains(d.docId())) {
                remaining.put(d.docId(), d);
            }
        }

        long tableCount = selected.stream().filter(p -> hasTableFlag(p)).count();
        long formulaCount = selected.stream().filter(p -> hasFormulaFlag(p)).count();

        for (DocMeta d : remaining.values()) {
            if (tableCount >= 8) break;
            if (!d.hasTable) continue;
            selected.add(d.path);
            selectedDocIds.add(d.docId());
            tableCount++;
        }
        for (DocMeta d : remaining.values()) {
            if (formulaCount >= 8) break;
            if (selectedDocIds.contains(d.docId())) continue;
            if (!d.hasFormula) continue;
            selected.add(d.path);
            selectedDocIds.add(d.docId());
            formulaCount++;
        }

        // Phase 3: enforce newspaper >= 3, ppt >= 3
        long newspaperCount = 0;
        long pptCount = 0;
        for (Path p : selected) {
            try {
                GoldenDocument g = mapper.readValue(p.toFile(), GoldenDocument.class);
                if ("newspaper".equals(g.getDocType())) newspaperCount++;
                if ("PPT2PDF".equals(g.getDocType())) pptCount++;
            } catch (Exception e) { /* skip */ }
        }
        for (DocMeta d : remaining.values()) {
            if (newspaperCount >= 3) break;
            if (selectedDocIds.contains(d.docId())) continue;
            if (!"newspaper".equals(d.docType)) continue;
            selected.add(d.path);
            selectedDocIds.add(d.docId());
            newspaperCount++;
        }
        for (DocMeta d : remaining.values()) {
            if (pptCount >= 3) break;
            if (selectedDocIds.contains(d.docId())) continue;
            if (!"PPT2PDF".equals(d.docType)) continue;
            selected.add(d.path);
            selectedDocIds.add(d.docId());
            pptCount++;
        }

        selected.sort(Comparator.comparing(p -> p.getFileName().toString()));
        return selected;
    }

    private static boolean hasTableFlag(Path p) {
        try { GoldenDocument g = mapper.readValue(p.toFile(), GoldenDocument.class);
            for (PageAnnotation page : g.getPages()) {
                if (page.getRegions() != null && page.getRegions().getTable() > 0) return true;
            } return false;
        } catch (Exception e) { return false; }
    }

    private static boolean hasFormulaFlag(Path p) {
        try { GoldenDocument g = mapper.readValue(p.toFile(), GoldenDocument.class);
            for (PageAnnotation page : g.getPages()) {
                if (page.getRegions() != null && page.getRegions().getFormula() > 0) return true;
                if (page.getFormulas() != null && !page.getFormulas().isEmpty()) return true;
            } return false;
        } catch (Exception e) { return false; }
    }

    private static record DocMeta(Path path, String docType, boolean hasTable, boolean hasFormula, String language) {
        String docId() { return path.getFileName().toString().replace(".json", ""); }
    }

    // =============================================================
    // Debug artifact: unmatched anchors + reading order comparison
    // =============================================================
    static DocDebug buildDebugInfo(GoldenDocument golden, PredictedDocument prediction) {
        List<AnchorDebug> unmatched = new ArrayList<>();
        Map<Integer, PredictedDocument.PredictedPage> pageMap = prediction.pages().stream()
                .collect(Collectors.toMap(PredictedDocument.PredictedPage::page, p -> p));

        for (PageAnnotation gp : golden.getPages()) {
            List<TextAnchor> anchors = gp.getTextAnchors();
            if (anchors == null) continue;
            for (TextAnchor a : anchors) {
                if (!"must_contain".equals(a.getType())) continue;
                PredictedDocument.PredictedPage pp = pageMap.get(gp.getPage());
                if (pp == null) {
                    unmatched.add(new AnchorDebug(a.getValue(), gp.getPage(), "page not found in prediction"));
                    continue;
                }
                String normAnchor = normalizeAnchor(a.getValue());
                String normText = ScoringUtils.normalizeText(pp.extractedText());
                if (!containsAnchor(normText, normAnchor)) {
                    unmatched.add(new AnchorDebug(a.getValue(), gp.getPage(), "anchor not found"));
                }
            }
        }

        List<ReadingOrderDebug> ro = new ArrayList<>();
        for (PageAnnotation gp : golden.getPages()) {
            List<String> goldenOrder = gp.getReadingOrder();
            if (goldenOrder == null || goldenOrder.isEmpty()) continue;
            PredictedDocument.PredictedPage pp = pageMap.get(gp.getPage());
            List<String> predOrder = (pp != null) ? pp.readingOrderLabels() : List.of();
            ro.add(new ReadingOrderDebug(gp.getPage(), goldenOrder, predOrder));
        }

        return new DocDebug(
                golden.getDocId(),
                golden.getDocType() != null ? golden.getDocType() : "unknown",
                golden.getLanguage() != null ? golden.getLanguage() : "unknown",
                unmatched, ro);
    }

    // mirror ParseGoldenScorer private helpers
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

    static record AnchorDebug(String value, int page, String reason) {}
    static record ReadingOrderDebug(int page, List<String> golden, List<String> predicted) {}
    static record DocDebug(
            String docId,
            String category,
            String language,
            List<AnchorDebug> unmatchedAnchors,
            List<ReadingOrderDebug> readingOrderComparison
    ) {}

    // =============================================================
    // Grouped report
    // =============================================================
    private void printGroupedReport(List<ParseScoreResult> results,
                                    Map<String, List<ParseScoreResult>> byCategory,
                                    List<DocDebug> debugInfos,
                                    Path debugDir) {
        System.out.println("\n============================================================");
        System.out.println("  STRATIFIED BENCHMARK REPORT");
        System.out.println("============================================================");

        // 1. Per-doc table
        System.out.println("\n--- Per-Doc Results ---");
        System.out.printf("%-80s %-14s %-8s %-8s %-8s %-8s %-8s%n",
                "docId", "category", "anchor_hit_rate", "ro_NED", "t_TEDS", "reg_rec", "parse_OK");
        System.out.println("-".repeat(145));
        for (ParseScoreResult r : results) {
            String cat = lookupCategory(r.docId(), debugInfos);
            String tTeds = r.tableTeds() != null ? String.format("%.4f", r.tableTeds()) : "N/A";
            System.out.printf("%-80s %-14s %-8.4f %-8.4f %-8s %-8.4f %-8b%n",
                    truncate(r.docId(), 78), cat, r.anchorHitRate(), r.readingOrderNed(),
                    tTeds, r.regionRecall(), r.parseSuccess());
        }

        // 2. Category means
        System.out.println("\n--- Category Means ---");
        System.out.printf("%-20s %-4s %-10s %-10s %-10s %-10s %-10s%n",
                "category", "N", "anchor_hit_rate", "ro_NED", "table_TEDS", "table_TEDS_S", "region_rec");
        System.out.println("-".repeat(90));
        for (var entry : byCategory.entrySet()) {
            String cat = entry.getKey();
            List<ParseScoreResult> catResults = entry.getValue();
            int n = catResults.size();
            double avganchorHitRate = catResults.stream().mapToDouble(ParseScoreResult::anchorHitRate).average().orElse(0);
            double avgRoNed = catResults.stream().mapToDouble(ParseScoreResult::readingOrderNed).average().orElse(0);
            double avgTableTeds = catResults.stream().filter(r -> r.tableTeds() != null)
                    .mapToDouble(ParseScoreResult::tableTeds).average().orElse(Double.NaN);
            double avgTableTedsS = catResults.stream().filter(r -> r.tableTedsS() != null)
                    .mapToDouble(ParseScoreResult::tableTedsS).average().orElse(Double.NaN);
            double avgRegionRecall = catResults.stream().mapToDouble(ParseScoreResult::regionRecall).average().orElse(0);
            System.out.printf("%-20s %-4d %-10.4f %-10.4f %-10.4f %-10.4f %-10.4f%n",
                    cat, n, avganchorHitRate, avgRoNed, avgTableTeds, avgTableTedsS, avgRegionRecall);
        }

        // 3. Global means
        System.out.println("\n--- Global Means ---");
        double globalanchorHitRate = results.stream().mapToDouble(ParseScoreResult::anchorHitRate).average().orElse(0);
        double globalRoNed = results.stream().mapToDouble(ParseScoreResult::readingOrderNed).average().orElse(0);
        double globalTableTeds = results.stream().filter(r -> r.tableTeds() != null)
                .mapToDouble(ParseScoreResult::tableTeds).average().orElse(Double.NaN);
        double globalTableTedsS = results.stream().filter(r -> r.tableTedsS() != null)
                .mapToDouble(ParseScoreResult::tableTedsS).average().orElse(Double.NaN);
        double globalRegionRecall = results.stream().mapToDouble(ParseScoreResult::regionRecall).average().orElse(0);
        long passCount = results.stream().filter(r -> r.gateStatus() == ParseScoreResult.GateStatus.PASS).count();
        double globalPassRate = passCount / (double) results.size();

        System.out.printf("  anchor_hit_rate:          %.4f%n", globalanchorHitRate);
        System.out.printf("  reading_order_NED: %.4f%n", globalRoNed);
        System.out.printf("  table_TEDS:        %.4f  (on %d docs with tables)%n",
                globalTableTeds, results.stream().filter(r -> r.tableTeds() != null).count());
        System.out.printf("  table_TEDS_S:      %.4f%n", globalTableTedsS);
        System.out.printf("  region_recall:     %.4f%n", globalRegionRecall);
        System.out.printf("  pass_rate:         %.2f%%  (%d/%d)%n",
                globalPassRate * 100, passCount, results.size());

        // 4. Comparison vs book-en-only baseline
        double baselineanchorHitRate = 0.8016;
        double baselineTableTeds = 0.7758;
        System.out.println("\n--- Comparison vs book-en-only baseline ---");
        System.out.printf("  anchor_hit_rate:    %.4f (stratified) vs %.4f (book-en-only) = %+.4f%n",
                globalanchorHitRate, baselineanchorHitRate, globalanchorHitRate - baselineanchorHitRate);
        System.out.printf("  table_TEDS:  %.4f (stratified) vs %.4f (book-en-only) = %+.4f%n",
                globalTableTeds, baselineTableTeds, globalTableTeds - baselineTableTeds);

        // 5. Table TEDS per doc with tables
        System.out.println("\n--- Per-Doc table_TEDS (docs with tables) ---");
        System.out.printf("%-80s %-14s %-10s %-10s%n",
                "docId", "category", "table_TEDS", "table_TEDS_S");
        System.out.println("-".repeat(120));
        for (ParseScoreResult r : results) {
            if (r.tableTeds() == null) continue;
            String cat = lookupCategory(r.docId(), debugInfos);
            System.out.printf("%-80s %-14s %-10.4f %-10.4f%n",
                    truncate(r.docId(), 78), cat, r.tableTeds(), r.tableTedsS() != null ? r.tableTedsS() : Double.NaN);
        }

        // 6. Debug artifact paths
        System.out.println("\n--- Debug Artifacts ---");
        System.out.println("  Directory: " + debugDir.toAbsolutePath());
        for (DocDebug dd : debugInfos) {
            System.out.printf("  %s: %d unmatched anchors, %d readingOrder pages%n",
                    dd.docId(), dd.unmatchedAnchors().size(), dd.readingOrderComparison().size());
        }

        System.out.println("\n============================================================");
    }

    private static String lookupCategory(String docId, List<DocDebug> debugInfos) {
        return debugInfos.stream()
                .filter(d -> d.docId().equals(docId))
                .map(DocDebug::category)
                .findFirst()
                .orElse("unknown");
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 3) + "...";
    }

    private static String mime(Path image) {
        String name = image.getFileName().toString().toLowerCase();
        if (name.endsWith(".jpg") || name.endsWith(".jpeg")) return "image/jpeg";
        if (name.endsWith(".png")) return "image/png";
        if (name.endsWith(".tif") || name.endsWith(".tiff")) return "image/tiff";
        if (name.endsWith(".bmp")) return "image/bmp";
        if (name.endsWith(".webp")) return "image/webp";
        return "application/octet-stream";
    }
}
