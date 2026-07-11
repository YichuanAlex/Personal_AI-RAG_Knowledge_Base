package com.winning.ihs.agentrt.rag.eval;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.rag.spi.DocumentBlock;
import com.winning.ihs.agentrt.rag.spi.ParsedArtifact;

import java.io.InputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 把 PaddleOCR-VL 的 legacy res.json（res.parsing_res_list，含 block_label/block_content）转成
 * ParsedArtifact 的 DocumentBlock 列表。
 *
 * <p>normalize_label / toType / headingLevel 与 PscRealArtifactChunkIntegrityTest 及
 * python-pipeline/server.py 的 _normalize_label 保持一致（对齐 Parser，非自创）。
 */
final class LegacyPaddleResLoader {

    private static final ObjectMapper M = new ObjectMapper();

    private LegacyPaddleResLoader() {}

    static List<DocumentBlock> loadBlocks(String resourcePath) throws Exception {
        try (InputStream in = LegacyPaddleResLoader.class.getResourceAsStream(resourcePath)) {
            if (in == null) throw new IllegalArgumentException("missing fixture: " + resourcePath);
            JsonNode root = M.readTree(in);
            JsonNode list = root.path("res").path("parsing_res_list");
            int pageIndex = root.path("res").path("page_index").asInt(0);
            int page = pageIndex + 1; // res.json page_index 为 0-based
            if (!list.isArray() || list.isEmpty()) {
                throw new IllegalArgumentException("empty parsing_res_list in " + resourcePath);
            }
            List<DocumentBlock> blocks = new ArrayList<>();
            int orderInPage = 0;
            for (JsonNode b : list) {
                String rawLabel = b.path("block_label").asText("text");
                String content = b.path("block_content").asText("");
                if (content == null) content = "";
                String norm = normalizeLabel(rawLabel);
                DocumentBlock.BlockType type = toType(norm);
                Map<String, String> meta = new LinkedHashMap<>();
                meta.put("rawLabel", rawLabel);
                int lvl = headingLevel(norm);
                if (lvl > 0) {
                    meta.put("headingLevel", String.valueOf(lvl));
                } else if (type == DocumentBlock.BlockType.HEADER) meta.put("blockRole", "header");
                else if (type == DocumentBlock.BlockType.FOOTER) meta.put("blockRole", "footer");
                else if (type == DocumentBlock.BlockType.PAGE_NUMBER) meta.put("blockRole", "page_number");

                String text = type == DocumentBlock.BlockType.TABLE ? null : content;
                String html = type == DocumentBlock.BlockType.TABLE ? content : null;
                String markdown = type == DocumentBlock.BlockType.TABLE ? null
                        : (type == DocumentBlock.BlockType.IMAGE ? null : content);

                blocks.add(new DocumentBlock(
                        "p" + page + ":b" + orderInPage, type, page, orderInPage,
                        text, markdown, html, null,
                        List.of(), null, meta, DocumentBlock.BlockQuality.ACCEPTED));
                orderInPage++;
            }
            return blocks;
        }
    }

    static ParsedArtifact loadArtifact(String resourcePath, String docId) throws Exception {
        List<DocumentBlock> blocks = loadBlocks(resourcePath);
        int page = blocks.isEmpty() ? 1 : blocks.get(0).pageNumber();
        return new ParsedArtifact(docId, docId + ".pdf", "application/pdf",
                "paddleocr-vl", "1.6-pipeline", null, page,
                null, null, null, null, null, null,
                blocks, null, ParsedArtifact.ArtifactStatus.SUCCESS, null, Instant.now());
    }

    static ParsedArtifact loadArtifact(List<String> resourcePaths, String docId) throws Exception {
        List<DocumentBlock> all = new ArrayList<>();
        for (String p : resourcePaths) all.addAll(loadBlocks(p));
        return new ParsedArtifact(docId, docId + ".pdf", "application/pdf",
                "paddleocr-vl", "1.6-pipeline", null, 7,
                null, null, null, null, null, null,
                all, null, ParsedArtifact.ArtifactStatus.SUCCESS, null, Instant.now());
    }

    private static String normalizeLabel(String label) {
        if (label == null) return "text";
        return switch (label.trim().toLowerCase()) {
            case "text", "abstract", "reference_content", "figure_title",
                 "table_title", "formula_number", "algorithm", "vision_footnote" -> "text";
            case "doc_title" -> "doc_title";
            case "title", "section_header", "section_heading" -> "section_heading";
            case "paragraph_title", "paragraph_heading" -> "paragraph_heading";
            case "header" -> "header";
            case "footer", "footer_image" -> "footer";
            case "number", "page_number" -> "page_number";
            case "table" -> "table";
            case "figure", "image", "chart", "seal" -> "figure";
            case "formula", "equation", "equation_isolated", "equation_inline", "inline_formula" -> "formula";
            default -> "text";
        };
    }

    private static DocumentBlock.BlockType toType(String norm) {
        return switch (norm) {
            case "doc_title", "section_heading", "paragraph_heading", "title" -> DocumentBlock.BlockType.HEADING;
            case "header" -> DocumentBlock.BlockType.HEADER;
            case "footer" -> DocumentBlock.BlockType.FOOTER;
            case "page_number" -> DocumentBlock.BlockType.PAGE_NUMBER;
            case "table" -> DocumentBlock.BlockType.TABLE;
            case "figure", "image" -> DocumentBlock.BlockType.IMAGE;
            case "formula" -> DocumentBlock.BlockType.EQUATION;
            default -> DocumentBlock.BlockType.TEXT;
        };
    }

    private static int headingLevel(String norm) {
        return switch (norm) {
            case "doc_title" -> 1;
            case "section_heading", "title" -> 2;
            case "paragraph_heading" -> 3;
            default -> 0;
        };
    }
}
