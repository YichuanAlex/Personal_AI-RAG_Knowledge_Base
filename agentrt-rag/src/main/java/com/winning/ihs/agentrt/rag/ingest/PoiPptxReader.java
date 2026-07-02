package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.spi.ParsedDocument;
import com.winning.ihs.agentrt.rag.spi.RagDocumentReader;
import org.apache.poi.xslf.usermodel.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * PPTX reader using Apache POI — preserves slide order and structure.
 *
 * <p>Registered for MIME: application/vnd.openxmlformats-officedocument.presentationml.presentation.
 * Extracts slide titles as ### headings and content paragraphs in slide order.
 * Useful for MDT discussion slides, medical presentations.</p>
 */
public class PoiPptxReader implements RagDocumentReader {

    private static final Logger log = LoggerFactory.getLogger(PoiPptxReader.class);

    @Override
    public List<String> supportedMimeTypes() {
        return List.of("application/vnd.openxmlformats-officedocument.presentationml.presentation");
    }

    @Override
    public ParsedDocument read(byte[] rawBytes, String title, String uri) {
        if (rawBytes == null || rawBytes.length == 0) {
            log.warn("PoiPptxReader: empty input for '{}'", title);
            return null;
        }
        String docTitle = title != null ? title : "untitled";

        try (XMLSlideShow pptx = new XMLSlideShow(new ByteArrayInputStream(rawBytes))) {
            List<XSLFSlide> slides = pptx.getSlides();
            StringBuilder sb = new StringBuilder();
            int slideNum = 1;

            for (XSLFSlide slide : slides) {
                String slideTitle = extractSlideTitle(slide);
                sb.append("\n### Slide ").append(slideNum);
                if (slideTitle != null && !slideTitle.isBlank()) {
                    sb.append(": ").append(slideTitle);
                }
                sb.append("\n\n");

                for (org.apache.poi.xslf.usermodel.XSLFShape shape : slide.getShapes()) {
                    String text = extractShapeText(shape);
                    if (text != null && !text.isBlank()) {
                        sb.append(text.trim()).append("\n\n");
                    }
                }

                sb.append("\n");
                slideNum++;
            }

            String text = sb.toString().trim();
            if (text.isEmpty()) {
                log.warn("PoiPptxReader: extracted empty text from '{}'", docTitle);
                return null;
            }

            Map<String, String> meta = new LinkedHashMap<>();
            meta.put("format", "pptx");
            meta.put("slideCount", String.valueOf(slides.size()));
            meta.put("extractionMethod", "native");

            log.info("PoiPptxReader: extracted {} chars from '{}' ({} slides)",
                    text.length(), docTitle, slides.size());
            return new ParsedDocument(docTitle, text, meta, uri);

        } catch (Exception e) {
            log.warn("PoiPptxReader: parse failed for '{}': {}", docTitle, e.getMessage());
            return null;
        }
    }

    private String extractSlideTitle(XSLFSlide slide) {
        for (XSLFShape shape : slide.getShapes()) {
            if (shape instanceof XSLFTextShape textShape) {
                try {
                    var placeholder = textShape.getPlaceholder();
                    if (placeholder != null) {
                        String ph = placeholder.toString().toLowerCase();
                        if (ph.contains("title") || ph.contains("centered_title") || ph.contains("subtitle")) {
                            String text = textShape.getText();
                            if (text != null && !text.isBlank()) return text.trim();
                        }
                    }
                } catch (Exception ignored) {}
            }
        }
        return null;
    }

    private String extractShapeText(XSLFShape shape) {
        if (shape instanceof XSLFTextShape textShape) {
            return textShape.getText();
        }
        if (shape instanceof XSLFTable table) {
            return tableToMarkdown(table);
        }
        return null;
    }

    private String tableToMarkdown(XSLFTable table) {
        List<XSLFTableRow> rows = table.getRows();
        if (rows.isEmpty()) return "";

        int maxCols = 0;
        for (XSLFTableRow row : rows) {
            if (row.getCells().size() > maxCols) maxCols = row.getCells().size();
        }
        if (maxCols == 0) return "";

        StringBuilder sb = new StringBuilder("\n\n");
        for (int i = 0; i < rows.size(); i++) {
            List<XSLFTableCell> cells = rows.get(i).getCells();
            sb.append("| ");
            for (int j = 0; j < maxCols; j++) {
                String cell = j < cells.size() ? cells.get(j).getText().replace("|", "\\|") : "";
                sb.append(cell).append(" | ");
            }
            sb.append("\n");
            if (i == 0) {
                sb.append("| ");
                for (int j = 0; j < maxCols; j++) sb.append("--- | ");
                sb.append("\n");
            }
        }
        sb.append("\n");
        return sb.toString();
    }
}
