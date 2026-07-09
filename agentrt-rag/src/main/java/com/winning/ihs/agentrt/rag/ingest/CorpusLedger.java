package com.winning.ihs.agentrt.rag.ingest;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.winning.ihs.agentrt.rag.spi.DocumentBlock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public class CorpusLedger {

    private static final Logger log = LoggerFactory.getLogger(CorpusLedger.class);
    private static final Pattern CJK_PATTERN = Pattern.compile("[\\u4e00-\\u9fff]");
    private static final ObjectMapper mapper = new ObjectMapper();

    public static ObjectNode buildEntry(
            String docId, String dept, String title,
            int pagesTotal, int pagesFromODL, int pagesFromVL,
            List<DocumentBlock> blocks,
            int noiseDropped,
            int vectorDim,
            double bgeCosine
    ) {
        ObjectNode entry = mapper.createObjectNode();
        entry.put("docId", docId);
        entry.put("dept", dept);
        entry.put("title", title);
        entry.put("pagesTotal", pagesTotal);
        entry.put("pagesFromODL", pagesFromODL);
        entry.put("pagesFromVL", pagesFromVL);

        int cjkTotal = 0;
        List<Integer> cjkPerPage = new ArrayList<>();
        Map<Integer, List<DocumentBlock>> byPage = blocks.stream()
                .collect(Collectors.groupingBy(DocumentBlock::pageNumber));
        for (int p = 1; p <= pagesTotal; p++) {
            List<DocumentBlock> pageBlocks = byPage.getOrDefault(p, List.of());
            String text = pageBlocks.stream()
                    .filter(b -> b.text() != null)
                    .map(DocumentBlock::text)
                    .collect(Collectors.joining("\n"));
            int cjk = (int) CJK_PATTERN.matcher(text).results().count();
            cjkTotal += cjk;
            cjkPerPage.add(cjk);
        }
        entry.put("cjkTotal", cjkTotal);
        ArrayNode cjkArr = entry.putArray("cjkPerPage");
        cjkPerPage.forEach(cjkArr::add);

        entry.put("noiseDropped", noiseDropped);

        long tables = blocks.stream().filter(b -> b.type() == DocumentBlock.BlockType.TABLE).count();
        long images = blocks.stream().filter(b -> b.type() == DocumentBlock.BlockType.IMAGE).count();
        entry.put("tables", (int) tables);
        entry.put("images", (int) images);

        entry.put("vectorDim", vectorDim);
        entry.put("bgeReal", bgeCosine > 0.6);

        long totalCjk = cjkTotal;
        String verdict = "PASS";
        if (totalCjk == 0 && pagesTotal > 0) {
            verdict = "NEEDS_REVIEW";
        } else if (totalCjk < 50 && pagesTotal > 0) {
            verdict = "NEEDS_REVIEW";
        }

        entry.put("verdict", verdict);
        return entry;
    }

    public static void writeJson(Path outputPath, List<ObjectNode> entries) {
        try {
            ObjectNode root = mapper.createObjectNode();
            root.put("generatedAt", new java.util.Date().toString());
            root.put("totalDocs", entries.size());
            root.put("silentSkip", 0);
            ArrayNode arr = root.putArray("docs");
            entries.forEach(arr::add);
            mapper.writerWithDefaultPrettyPrinter().writeValue(outputPath.toFile(), root);
            log.info("CorpusLedger: written {} entries to {}", entries.size(), outputPath);
        } catch (Exception e) {
            log.error("CorpusLedger: write failed: {}", e.getMessage(), e);
        }
    }
}
