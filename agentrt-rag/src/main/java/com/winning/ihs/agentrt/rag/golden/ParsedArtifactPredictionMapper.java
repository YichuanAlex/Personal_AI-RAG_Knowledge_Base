package com.winning.ihs.agentrt.rag.golden;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.rag.spi.DocumentBlock;
import com.winning.ihs.agentrt.rag.spi.ParsedArtifact;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class ParsedArtifactPredictionMapper {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ParsedArtifactPredictionMapper() {}

    public static PredictedDocument from(ParsedArtifact artifact) {
        if (artifact == null) {
            return new PredictedDocument(null, false, "artifact is null", List.of());
        }
        if (artifact.status() == ParsedArtifact.ArtifactStatus.FAILED) {
            return new PredictedDocument(artifact.docId(), false, artifact.errorMessage(), List.of());
        }

        Map<Integer, PageBuilder> pages = new LinkedHashMap<>();
        List<DocumentBlock> blocks = artifact.blocks() != null ? artifact.blocks() : List.of();
        blocks.stream()
                .filter(b -> b != null && b.quality() != DocumentBlock.BlockQuality.REJECTED)
                .sorted(Comparator.comparingInt(DocumentBlock::pageNumber).thenComparingInt(DocumentBlock::order))
                .forEach(block -> pages.computeIfAbsent(block.pageNumber(), PageBuilder::new).add(block));

        List<PredictedDocument.PredictedPage> predictedPages = pages.values().stream()
                .map(PageBuilder::toPage)
                .toList();
        return new PredictedDocument(artifact.docId(), true, artifact.errorMessage(), predictedPages);
    }

    private static String label(DocumentBlock.BlockType type) {
        if (type == null) return "text";
        return switch (type) {
            case HEADING -> "title";
            case TABLE -> "table";
            case IMAGE -> "figure";
            case EQUATION -> "formula";
            default -> "text";
        };
    }

    private static class PageBuilder {
        private final int page;
        private int title;
        private int text;
        private int table;
        private int figure;
        private int formula;
        private int garbled;
        private boolean hasPageNumberMetadata = true;
        private boolean regionCountsApplied;
        private final List<String> readingOrder = new ArrayList<>();
        private final List<PredictedDocument.PredictedTable> tables = new ArrayList<>();
        private final StringBuilder extractedText = new StringBuilder();

        PageBuilder(int page) { this.page = page; }

        void add(DocumentBlock block) {
            applyRegionCounts(block);
            String label = label(block.type());
            if (!regionCountsApplied) {
                switch (label) {
                    case "title" -> title++;
                    case "table" -> table++;
                    case "figure" -> figure++;
                    case "formula" -> formula++;
                    default -> text++;
                }
            }
            readingOrder.add(label);
            if ("table".equals(label) && block.html() != null && !block.html().isBlank()) {
                tables.add(new PredictedDocument.PredictedTable(block.id(), block.html()));
            }
            if (block.pageNumber() < 1) hasPageNumberMetadata = false;
            if (block.quality() == DocumentBlock.BlockQuality.DEGRADED) garbled++;
            String content = block.text() != null && !block.text().isBlank() ? block.text() : block.markdown();
            if (content != null && !content.isBlank()) extractedText.append(content).append('\n');
        }

        private void applyRegionCounts(DocumentBlock block) {
            if (regionCountsApplied || block.metadata() == null) return;
            String regions = block.metadata().get("regions");
            if (regions == null || regions.isBlank()) return;
            try {
                JsonNode node = MAPPER.readTree(regions);
                title = count(node, "title", "paragraph_title", "doc_title");
                table = count(node, "table");
                figure = count(node, "figure", "image", "chart");
                formula = count(node, "formula", "equation", "equation_isolated", "equation_inline");
                int known = title + table + figure + formula;
                int total = 0;
                var fields = node.fields();
                while (fields.hasNext()) total += fields.next().getValue().asInt(0);
                text = Math.max(0, total - known);
                regionCountsApplied = total > 0;
            } catch (Exception ignored) {
                regionCountsApplied = false;
            }
        }

        private int count(JsonNode node, String... keys) {
            int total = 0;
            for (String key : keys) total += node.path(key).asInt(0);
            return total;
        }

        PredictedDocument.PredictedPage toPage() {
            return new PredictedDocument.PredictedPage(
                    page, title, text, table, figure, formula,
                    readingOrder, extractedText.toString(), garbled, hasPageNumberMetadata, tables);
        }
    }
}
