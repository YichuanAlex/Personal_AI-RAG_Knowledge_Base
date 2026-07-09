package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.spi.DocumentBlock;
import com.winning.ihs.agentrt.rag.spi.ParsedArtifact;
import com.winning.ihs.agentrt.rag.spi.ParserEngine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public class TieredParserEngine implements ParserEngine {

    private static final Logger log = LoggerFactory.getLogger(TieredParserEngine.class);

    private static final Pattern CJK_PATTERN = Pattern.compile("[\\u4e00-\\u9fff]");

    private static final int GOOD_CJK_THRESHOLD = 150;

    private final OpenDataLoaderParserEngine odl;
    private final ParserEngine vlFallback;
    private final boolean vlAvailable;

    public TieredParserEngine(OpenDataLoaderParserEngine odl, ParserEngine vlFallback) {
        this.odl = odl;
        this.vlFallback = vlFallback;
        this.vlAvailable = vlFallback != null && vlFallback.isAvailable()
                && "paddleocr-vl".equals(vlFallback.name());
        if (!vlAvailable) {
            log.info("TieredParser: VL fallback not available, ODL-only mode");
        }
    }

    @Override
    public String name() { return "tiered"; }

    @Override
    public String version() { return odl.version() + "+vl"; }

    @Override
    public boolean isAvailable() { return odl.isAvailable(); }

    @Override
    public boolean healthCheck() { return odl.healthCheck(); }

    @Override
    public String description() {
        return "Tiered parser: ODL primary + VL per-page fallback";
    }

    @Override
    public List<String> supportedMimeTypes() {
        return List.of("application/pdf");
    }

    @Override
    public ParsedArtifact parse(byte[] rawBytes, String fileName, String mimeType,
                                Map<String, Object> processConfig) {
        if (!odl.isAvailable()) {
            return ParsedArtifact.failed(fileName, mimeType, name(), version(),
                    "ODL not available");
        }

        String docId = (processConfig != null && processConfig.get("docId") instanceof String s && !s.isBlank())
                ? s : "doc-" + UUID.randomUUID().toString().substring(0, 8);
        Map<String, Object> cfg = processConfig != null ? new HashMap<>(processConfig) : new HashMap<>();
        cfg.put("docId", docId);

        ParsedArtifact odlResult = odl.parse(rawBytes, fileName, mimeType, cfg);
        if (odlResult.status() == ParsedArtifact.ArtifactStatus.FAILED) {
            log.warn("TieredParser: ODL failed for '{}', falling back to VL: {}", fileName, odlResult.errorMessage());
            if (vlAvailable && vlFallback.healthCheck()) {
                try {
                    ParsedArtifact vlResult = vlFallback.parse(rawBytes, fileName, mimeType, cfg);
                    if (vlResult != null && vlResult.status() != ParsedArtifact.ArtifactStatus.FAILED) {
                        return vlResult;
                    }
                } catch (Exception e) {
                    log.warn("TieredParser: VL fallback also failed for '{}': {}", fileName, e.getMessage());
                }
            }
            return odlResult;
        }

        List<DocumentBlock> odlBlocks = odlResult.blocks() != null ? odlResult.blocks() : List.of();
        int pageCount = odlResult.pageCount();
        if (pageCount <= 0) pageCount = estimatePageCount(odlBlocks);

        Map<Integer, PageHealth> healthMap = assessPageHealth(odlBlocks, pageCount);

        List<Integer> badPages = new ArrayList<>();
        for (int p = 1; p <= pageCount; p++) {
            PageHealth h = healthMap.getOrDefault(p, new PageHealth(0, false));
            if (h.cjkCount < GOOD_CJK_THRESHOLD && !h.allImages) {
                badPages.add(p);
            }
        }

        log.info("TieredParser: '{}' - {} pages: {} GOOD, {} LOW/BROKEN",
                fileName, pageCount, pageCount - badPages.size(), badPages.size());

        List<DocumentBlock> finalBlocks = new ArrayList<>(odlBlocks);
        int vlPagesUsed = 0;

        if (!badPages.isEmpty() && vlAvailable && vlFallback.healthCheck()) {
            ParsedArtifact vlResult = null;
            try {
                var vlFuture = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                    try {
                        return vlFallback.parse(rawBytes, fileName, mimeType, cfg);
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                });
                vlResult = vlFuture.get(30, java.util.concurrent.TimeUnit.SECONDS);
            } catch (java.util.concurrent.TimeoutException e) {
                log.warn("TieredParser: VL fallback timed out for '{}' (30s), using ODL result", fileName);
            } catch (Exception e) {
                log.warn("TieredParser: VL fallback failed for '{}': {}", fileName, e.getMessage());
            }

            if (vlResult != null && vlResult.status() != ParsedArtifact.ArtifactStatus.FAILED
                    && vlResult.blocks() != null) {
                Map<Integer, List<DocumentBlock>> vlBlocksByPage = vlResult.blocks().stream()
                        .filter(b -> b.type() != DocumentBlock.BlockType.IMAGE
                                || (b.text() != null && !b.text().isBlank()))
                        .collect(Collectors.groupingBy(DocumentBlock::pageNumber));

                for (int p : badPages) {
                    List<DocumentBlock> vlPageBlocks = vlBlocksByPage.get(p);
                    if (vlPageBlocks == null || vlPageBlocks.isEmpty()) continue;

                    String vlText = vlPageBlocks.stream()
                            .filter(b -> b.text() != null)
                            .map(DocumentBlock::text)
                            .collect(Collectors.joining("\n"));
                    long vlCjk = CJK_PATTERN.matcher(vlText).results().count();

                    if (vlCjk >= 20) {
                        finalBlocks.removeIf(b -> b.pageNumber() == p
                                && (b.type() == DocumentBlock.BlockType.TEXT
                                    || b.type() == DocumentBlock.BlockType.UNKNOWN));
                        for (DocumentBlock vb : vlPageBlocks) {
                            Map<String, String> vm = new LinkedHashMap<>(
                                    vb.metadata() != null ? vb.metadata() : Map.of());
                            vm.put("source", "vl-fallback");
                            DocumentBlock replaced = new DocumentBlock(
                                    vb.id(), vb.type(), vb.pageNumber(),
                                    vb.order(), vb.text(), vb.markdown(), vb.html(),
                                    vb.bbox(), vb.headingPath(), vb.assetPath(),
                                    vm, vb.quality()
                            );
                            finalBlocks.add(replaced);
                        }
                        vlPagesUsed++;
                        log.info("TieredParser: page {} VL fallback added {} blocks (cjk={})",
                                p, vlPageBlocks.size(), vlCjk);
                    }
                }
                finalBlocks.sort(Comparator.comparingInt(DocumentBlock::pageNumber)
                        .thenComparingInt(DocumentBlock::order));
            }
        }

        boolean hasContent = finalBlocks.stream().anyMatch(b ->
                b.text() != null && !b.text().isBlank()
                && b.quality() != DocumentBlock.BlockQuality.REJECTED);

        log.info("TieredParser: '{}' final: {} blocks, {} pages VL-fallback'ed",
                fileName, finalBlocks.size(), vlPagesUsed);

        return new ParsedArtifact(
                docId, fileName, mimeType, name(), version(),
                null, pageCount,
                odlResult.parsedMarkdownPath(), odlResult.blocksPath(),
                odlResult.contentListPath(), odlResult.qualityReportPath(),
                odlResult.assetsDir(), odlResult.rawJsonPath(),
                finalBlocks, null,
                hasContent ? ParsedArtifact.ArtifactStatus.SUCCESS : ParsedArtifact.ArtifactStatus.PARTIAL,
                null, Instant.now()
        );
    }

    static class PageHealth {
        final int cjkCount;
        final boolean allImages;

        PageHealth(int cjk, boolean allImages) {
            this.cjkCount = cjk;
            this.allImages = allImages;
        }
    }

    private Map<Integer, PageHealth> assessPageHealth(List<DocumentBlock> blocks, int pageCount) {
        Map<Integer, PageHealth> result = new HashMap<>();
        for (int p = 1; p <= pageCount; p++) {
            int finalP = p;
            List<DocumentBlock> pageBlocks = blocks.stream()
                    .filter(b -> b.pageNumber() == finalP).toList();
            if (pageBlocks.isEmpty()) {
                result.put(p, new PageHealth(0, false));
                continue;
            }
            StringBuilder sb = new StringBuilder();
            boolean allImages = true;
            for (DocumentBlock b : pageBlocks) {
                if (b.type() != DocumentBlock.BlockType.IMAGE) allImages = false;
                if (b.text() != null) sb.append(b.text());
            }
            int cjk = (int) CJK_PATTERN.matcher(sb.toString()).results().count();
            result.put(p, new PageHealth(cjk, allImages));
        }
        return result;
    }

    private int estimatePageCount(List<DocumentBlock> blocks) {
        return blocks.stream().mapToInt(DocumentBlock::pageNumber).max().orElse(0);
    }
}
