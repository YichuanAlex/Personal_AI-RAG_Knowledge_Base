package com.winning.ihs.agentrt.rag.golden;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.rag.spi.DocumentBlock;
import com.winning.ihs.agentrt.rag.spi.QualityReport;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public class ParseInspectionRunLoader {
    private static final ObjectMapper mapper = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    public ParseInspectionRun load(Path runDir, Path goldenDir, Path scoreDir) throws IOException {
        Path safeRunDir = runDir.toAbsolutePath().normalize();
        Path safeGoldenDir = goldenDir.toAbsolutePath().normalize();
        List<String> warnings = new ArrayList<>();
        List<InspectionDocument> documents = new ArrayList<>();

        try (var stream = Files.list(safeGoldenDir)) {
            for (Path goldenFile : stream.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                GoldenDocument golden = mapper.readValue(goldenFile.toFile(), GoldenDocument.class);
                documents.add(loadDocument(safeRunDir, scoreDir, golden, warnings));
            }
        }

        documents.sort(Comparator.comparing(InspectionDocument::docId));
        return new ParseInspectionRun(safeRunDir.getFileName().toString(), documents, List.copyOf(warnings));
    }

    private InspectionDocument loadDocument(Path runDir, Path scoreDir, GoldenDocument golden,
                                            List<String> runWarnings) throws IOException {
        String docId = golden.getDocId();
        Path docDir = runDir.resolve(docId).normalize();
        List<String> missing = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        if (!docDir.startsWith(runDir) || !Files.isDirectory(docDir)) {
            missing.add("MISSING_ARTIFACT_DIR");
            return new InspectionDocument(docId, golden, null, "", List.of(), null, null, null,
                    List.of(), List.of(), List.of(), List.of(), List.copyOf(missing), List.copyOf(warnings));
        }

        String parsedMarkdown = readOptionalString(docDir.resolve("parsed.md"), missing, "MISSING_PARSED_MD");
        List<DocumentBlock> blocks = readBlocks(docDir.resolve("blocks.jsonl"), missing, warnings);
        QualityReport quality = readOptional(docDir.resolve("quality.json"), QualityReport.class, missing, "MISSING_QUALITY_JSON");
        JsonNode resJson = readOptionalJson(docDir.resolve("res.json"), missing, "MISSING_RES_JSON");
        JsonNode ledgerJson = readOptionalJson(docDir.resolve("ledger.json"), missing, "MISSING_LEDGER_JSON");
        ParseScoreResult score = readScore(docDir, scoreDir, docId, missing);

        if (resJson != null) validateJsonPaths(resJson, docDir, warnings, "res.json");
        if (ledgerJson != null) validateJsonPaths(ledgerJson, docDir, warnings, "ledger.json");

        List<VisualAsset> images = scanImages(docDir, runDir, warnings);
        List<VisualAsset> pageImages = images.stream()
                .filter(a -> !containsAny(a.path(), "overlay", "s2", "s4", "s5", "crop"))
                .toList();
        List<VisualAsset> overlays = images.stream()
                .filter(a -> containsAny(a.path(), "overlay", "s2"))
                .toList();
        List<VisualAsset> s4Crops = images.stream()
                .filter(a -> containsAny(a.path(), "s4", "crop"))
                .toList();
        List<CropTextPair> s5Pairs = pairS5(docDir, runDir, images, warnings);

        if (pageImages.isEmpty()) missing.add("MISSING_PAGE_IMAGE");
        if (overlays.isEmpty()) missing.add("MISSING_OVERLAY_IMAGE");
        if (s4Crops.isEmpty()) missing.add("MISSING_S4_CROPS");
        if (s5Pairs.isEmpty()) missing.add("MISSING_S5_PAIRS");

        runWarnings.addAll(warnings.stream().map(w -> docId + ": " + w).toList());
        return new InspectionDocument(docId, golden, score, parsedMarkdown, blocks, quality, resJson, ledgerJson,
                pageImages, overlays, s4Crops, s5Pairs, List.copyOf(missing), List.copyOf(warnings));
    }

    private static String readOptionalString(Path path, List<String> missing, String missingState) throws IOException {
        if (!Files.exists(path)) {
            missing.add(missingState);
            return "";
        }
        return Files.readString(path);
    }

    private static <T> T readOptional(Path path, Class<T> type, List<String> missing, String missingState) throws IOException {
        if (!Files.exists(path)) {
            missing.add(missingState);
            return null;
        }
        return mapper.readValue(path.toFile(), type);
    }

    private static JsonNode readOptionalJson(Path path, List<String> missing, String missingState) throws IOException {
        if (!Files.exists(path)) {
            missing.add(missingState);
            return null;
        }
        return mapper.readTree(path.toFile());
    }

    private static List<DocumentBlock> readBlocks(Path path, List<String> missing, List<String> warnings) throws IOException {
        if (!Files.exists(path)) {
            missing.add("MISSING_BLOCKS_JSONL");
            return List.of();
        }
        List<DocumentBlock> blocks = new ArrayList<>();
        List<String> lines = Files.readAllLines(path);
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isBlank()) continue;
            try {
                blocks.add(mapper.readValue(line, DocumentBlock.class));
            } catch (Exception e) {
                warnings.add("BAD_BLOCKS_JSONL_LINE " + (i + 1));
            }
        }
        return List.copyOf(blocks);
    }

    private static ParseScoreResult readScore(Path docDir, Path scoreDir, String docId, List<String> missing) throws IOException {
        List<Path> candidates = new ArrayList<>();
        candidates.add(docDir.resolve("score.json"));
        candidates.add(docDir.resolve(docId + ".json"));
        if (scoreDir != null) candidates.add(scoreDir.toAbsolutePath().normalize().resolve(docId + ".json"));
        for (Path candidate : candidates) {
            if (Files.exists(candidate)) return mapper.readValue(candidate.toFile(), ParseScoreResult.class);
        }
        missing.add("MISSING_SCORE_JSON");
        return null;
    }

    private static List<VisualAsset> scanImages(Path docDir, Path runDir, List<String> warnings) throws IOException {
        List<VisualAsset> assets = new ArrayList<>();
        try (var walk = Files.walk(docDir)) {
            for (Path path : walk.filter(Files::isRegularFile).sorted().toList()) {
                if (!isImage(path)) continue;
                Path safe = path.toAbsolutePath().normalize();
                if (!safe.startsWith(runDir)) {
                    warnings.add("SKIP_PATH_ESCAPE " + path);
                    continue;
                }
                assets.add(new VisualAsset(path.getFileName().toString(), safe, runDir.relativize(safe).toString()));
            }
        }
        return List.copyOf(assets);
    }

    private static List<CropTextPair> pairS5(Path docDir, Path runDir, List<VisualAsset> images, List<String> warnings) throws IOException {
        List<CropTextPair> pairs = new ArrayList<>();
        for (VisualAsset image : images) {
            if (!containsAny(image.path(), "s5")) continue;
            String stem = stem(image.path().getFileName().toString());
            Path textPath = image.path().getParent().resolve(stem + ".txt").normalize();
            if (!textPath.startsWith(runDir)) {
                warnings.add("SKIP_PATH_ESCAPE " + textPath);
                continue;
            }
            String text = Files.exists(textPath) ? Files.readString(textPath) : "";
            pairs.add(new CropTextPair(image, text, Files.exists(textPath) ? runDir.relativize(textPath).toString() : ""));
        }
        return List.copyOf(pairs);
    }

    private static void validateJsonPaths(JsonNode node, Path docDir, List<String> warnings, String source) {
        if (node == null) return;
        if (node.isObject()) {
            node.fields().forEachRemaining(entry -> {
                String key = entry.getKey().toLowerCase(Locale.ROOT);
                JsonNode value = entry.getValue();
                if (value.isTextual() && containsAny(key, "path", "file", "image", "crop", "overlay", "asset")) {
                    Path candidate = docDir.resolve(value.asText()).normalize();
                    if (!candidate.startsWith(docDir)) warnings.add("PATH_ESCAPE " + source + " " + entry.getKey());
                }
                validateJsonPaths(value, docDir, warnings, source);
            });
        } else if (node.isArray()) {
            node.forEach(child -> validateJsonPaths(child, docDir, warnings, source));
        }
    }

    private static boolean isImage(Path path) {
        String s = path.getFileName().toString().toLowerCase(Locale.ROOT);
        return s.endsWith(".png") || s.endsWith(".jpg") || s.endsWith(".jpeg") || s.endsWith(".webp");
    }

    private static boolean containsAny(Path path, String... needles) {
        return containsAny(path.toString().toLowerCase(Locale.ROOT), needles);
    }

    private static boolean containsAny(String haystack, String... needles) {
        String h = haystack.toLowerCase(Locale.ROOT);
        for (String needle : needles) {
            if (h.contains(needle.toLowerCase(Locale.ROOT))) return true;
        }
        return false;
    }

    private static String stem(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    public record ParseInspectionRun(String runId, List<InspectionDocument> documents, List<String> warnings) {}

    public record InspectionDocument(
            String docId,
            GoldenDocument golden,
            ParseScoreResult score,
            String parsedMarkdown,
            List<DocumentBlock> blocks,
            QualityReport quality,
            JsonNode resJson,
            JsonNode ledgerJson,
            List<VisualAsset> pageImages,
            List<VisualAsset> overlays,
            List<VisualAsset> s4Crops,
            List<CropTextPair> s5Pairs,
            List<String> missingStates,
            List<String> warnings
    ) {}

    public record VisualAsset(String label, Path path, String relativePath) {}

    public record CropTextPair(VisualAsset crop, String text, String textRelativePath) {}
}
