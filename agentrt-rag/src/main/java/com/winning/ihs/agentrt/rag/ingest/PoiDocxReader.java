package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.spi.ParsedDocument;
import com.winning.ihs.agentrt.rag.spi.RagDocumentReader;
import org.apache.poi.xwpf.usermodel.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * DOCX reader using Apache POI — preserves heading hierarchy, table structure, and paragraphs.
 *
 * <p>Registered for MIME: application/vnd.openxmlformats-officedocument.wordprocessingml.document.
 * Takes priority over Tika for .docx files since Tika flattens structure.</p>
 */
public class PoiDocxReader implements RagDocumentReader {

    private static final Logger log = LoggerFactory.getLogger(PoiDocxReader.class);
    private static final long MAX_INLINE_IMAGE_BYTES = 2L * 1024 * 1024;

    @Override
    public List<String> supportedMimeTypes() {
        return List.of("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
    }

    @Override
    public ParsedDocument read(byte[] rawBytes, String title, String uri) {
        if (rawBytes == null || rawBytes.length == 0) {
            log.warn("PoiDocxReader: empty input for '{}'", title);
            return null;
        }
        String docTitle = title != null ? title : "untitled";

        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(rawBytes))) {
            StringBuilder sb = new StringBuilder();
            int imageCount = 0;

            for (IBodyElement el : doc.getBodyElements()) {
                if (el instanceof XWPFParagraph para) {
                    imageCount += appendParagraph(para, sb);
                } else if (el instanceof XWPFTable table) {
                    appendTable(table, sb);
                }
            }

            List<XWPFPictureData> allPics = doc.getAllPictures();
            if (imageCount == 0 && allPics != null && !allPics.isEmpty()) {
                for (XWPFPictureData pic : allPics) {
                    appendInlineImage(pic, sb);
                    imageCount++;
                }
            }

            String text = sb.toString().replaceAll("\\n{4,}", "\n\n\n").trim();
            if (text.isEmpty()) {
                log.warn("PoiDocxReader: extracted empty text from '{}'", docTitle);
                return null;
            }

            Map<String, String> meta = new LinkedHashMap<>();
            meta.put("format", "docx");
            meta.put("extractionMethod", "native");
            if (imageCount > 0) meta.put("embeddedImages", String.valueOf(imageCount));

            log.info("PoiDocxReader: extracted {} chars {} images from '{}'", text.length(), imageCount, docTitle);
            return new ParsedDocument(docTitle, text, meta, uri);

        } catch (Exception e) {
            log.warn("PoiDocxReader: parse failed for '{}': {}", docTitle, e.getMessage());
            return null;
        }
    }

    private int appendParagraph(XWPFParagraph para, StringBuilder sb) {
        String style = para.getStyle();
        int imgCount = 0;

        List<XWPFRun> runs = para.getRuns();
        if (runs != null) {
            for (XWPFRun run : runs) {
                List<XWPFPicture> pictures = run.getEmbeddedPictures();
                if (pictures == null || pictures.isEmpty()) continue;
                for (XWPFPicture pic : pictures) {
                    XWPFPictureData picData = pic.getPictureData();
                    if (picData != null) {
                        appendInlineImage(picData, sb);
                        imgCount++;
                    }
                }
            }
        }

        String text = para.getText();
        if (text == null || text.isBlank()) {
            sb.append("\n");
            return imgCount;
        }

        int headingLevel = detectHeadingLevel(style);
        if (headingLevel > 0) {
            sb.append("\n\n").append("#".repeat(headingLevel)).append(" ").append(text.trim()).append("\n\n");
        } else {
            sb.append(text.trim()).append("\n\n");
        }
        return imgCount;
    }

    private int detectHeadingLevel(String style) {
        if (style == null) return 0;
        String s = style.toLowerCase();
        if (s.startsWith("heading") || s.startsWith("heading ")) {
            String num = s.replaceAll("[^0-9]", "");
            if (!num.isEmpty()) {
                try { return Integer.parseInt(num); } catch (NumberFormatException ignored) {}
            }
        }
        if (s.matches("[1-6]")) {
            return Integer.parseInt(s);
        }
        return 0;
    }

    private void appendInlineImage(XWPFPictureData picData, StringBuilder sb) {
        byte[] data = picData.getData();
        if (data == null || data.length == 0) return;
        String ext = picData.suggestFileExtension();
        if (ext == null || ext.isBlank()) ext = "png";
        String mime = "image/" + ("jpg".equals(ext) ? "jpeg" : ext);
        if (data.length > MAX_INLINE_IMAGE_BYTES) {
            sb.append("\n\n[Image: ").append(ext).append(" (").append(data.length / 1024).append(" KB) — too large to inline]\n\n");
            return;
        }
        String b64 = Base64.getEncoder().encodeToString(data);
        sb.append("\n\n<img src=\"data:").append(mime).append(";base64,").append(b64).append("\">\n\n");
    }

    private void appendTable(XWPFTable table, StringBuilder sb) {
        List<XWPFTableRow> rows = table.getRows();
        if (rows.isEmpty()) return;

        int maxCols = 0;
        for (XWPFTableRow row : rows) {
            if (row.getTableCells().size() > maxCols) maxCols = row.getTableCells().size();
        }
        if (maxCols == 0) return;

        sb.append("\n\n");
        for (int i = 0; i < rows.size(); i++) {
            List<XWPFTableCell> cells = rows.get(i).getTableCells();
            sb.append("| ");
            for (int j = 0; j < maxCols; j++) {
                String cell = j < cells.size() ? cells.get(j).getText().replace("|", "\\|").trim() : "";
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
    }
}
