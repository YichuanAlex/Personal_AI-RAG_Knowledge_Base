package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.spi.ParsedDocument;
import com.winning.ihs.agentrt.rag.spi.RagDocumentReader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * PDF 文档读取器 —— 使用 Apache PDFBox 提取纯文本。
 *
 * <p>实现 {@link RagDocumentReader} SPI，注册 MIME {@code application/pdf}。
 * PDFBox 通过反射加载（<code>optional=true</code>），不可用时优雅降级返回 null。</p>
 *
 * <p>无文本层的扫描件 PDF 会提取到空文本，返回 null——后续 Phase 3 由 PaddleOcrReader 接管。</p>
 *
 * <p>P2 增强：提取后启发式检测表格区域，转为 Markdown table。
 * 表格检测失败时退化回纯文本，不影响正常提取。</p>
 */
public class PdfDocumentReader implements RagDocumentReader {

    private static final Logger log = LoggerFactory.getLogger(PdfDocumentReader.class);

    @Override
    public List<String> supportedMimeTypes() {
        return List.of("application/pdf");
    }

    @Override
    public ParsedDocument read(byte[] pdfBytes, String title, String uri) {
        if (pdfBytes == null || pdfBytes.length == 0) {
            log.warn("PDF bytes empty for '{}'", title);
            return null;
        }
        String docTitle = title != null ? title : "untitled";

        try {
            Class<?> loaderClass = Class.forName("org.apache.pdfbox.Loader");
            Class<?> pdfDocClass = Class.forName("org.apache.pdfbox.pdmodel.PDDocument");
            Class<?> stripperClass = Class.forName("org.apache.pdfbox.text.PDFTextStripper");

            Object pdfDoc = loaderClass.getMethod("loadPDF", byte[].class)
                    .invoke(null, (Object) pdfBytes);

            Object stripper = stripperClass.getDeclaredConstructor().newInstance();
            String text = (String) stripperClass.getMethod("getText", pdfDocClass).invoke(stripper, pdfDoc);
            pdfDocClass.getMethod("close").invoke(pdfDoc);

            if (text == null || text.isBlank()) {
                log.warn("PDF extracted empty text for '{}' (may be scanned PDF without text layer)", docTitle);
                return null;
            }

            // P2: 启发式表格检测 → Markdown table
            String enhanced = enhanceTables(text);

            Map<String, String> meta = new LinkedHashMap<>();
            meta.put("format", "pdf");
            meta.put("contentType", "application/pdf");
            meta.put("extractionMethod", "native");

            log.info("PDF reader extracted {} chars from '{}'", enhanced.length(), docTitle);
            return new ParsedDocument(docTitle, enhanced, meta, uri);

        } catch (ClassNotFoundException e) {
            log.warn("PDFBox not on classpath, PDF reading disabled. Add 'org.apache.pdfbox:pdfbox' dependency.");
            return null;
        } catch (Exception e) {
            log.warn("PDF parse failed for '{}': {}", docTitle, e.getMessage());
            return null;
        }
    }

    /**
     * 启发式表格检测：扫描连续非空行，若多行有相似的空白分隔模式（列数≥2），
     * 则视为表格区域并转为 Markdown table。不匹配的区域保持原样。
     */
    private String enhanceTables(String text) {
        String[] lines = text.split("\\n");
        StringBuilder result = new StringBuilder();
        List<String[]> tableAccum = new ArrayList<>();

        for (String line : lines) {
            String stripped = line.strip();
            if (stripped.isEmpty()) {
                flushTableAccum(tableAccum, result);
                result.append("\n");
                continue;
            }

            // 检测 columnar 文本：多个空白分隔
            String[] cols = stripped.split("\\s{2,}");
            if (cols.length >= 2) {
                int nonEmpty = 0;
                for (String col : cols) {
                    if (!col.isBlank()) nonEmpty++;
                }
                if (nonEmpty >= 2) {
                    tableAccum.add(cols);
                    continue;
                }
            }

            // 非表格行：先 flush 已累积的表格，再输出本行
            flushTableAccum(tableAccum, result);
            result.append(stripped).append("\n");
        }
        flushTableAccum(tableAccum, result);

        String out = result.toString().replaceAll("\\n{4,}", "\n\n\n").trim();
        return out.isEmpty() ? text : out;
    }

    /** 将累积的表格行转为 Markdown table 并写入。 */
    private void flushTableAccum(List<String[]> accum, StringBuilder sb) {
        if (accum.isEmpty()) return;

        // 计算最大列数
        int maxCols = 0;
        for (String[] row : accum) {
            if (row.length > maxCols) maxCols = row.length;
        }
        if (maxCols < 2) {
            // 退化为纯文本
            for (String[] row : accum) {
                sb.append(String.join("  ", row)).append("\n");
            }
            accum.clear();
            return;
        }

        sb.append("\n\n");
        for (int r = 0; r < accum.size(); r++) {
            String[] row = accum.get(r);
            sb.append("| ");
            for (int c = 0; c < maxCols; c++) {
                String cell = c < row.length ? row[c].replace("|", "\\|").trim() : "";
                sb.append(cell).append(" | ");
            }
            sb.append("\n");
            if (r == 0) {
                sb.append("| ");
                for (int c = 0; c < maxCols; c++) sb.append("--- | ");
                sb.append("\n");
            }
        }
        sb.append("\n");
        accum.clear();
    }
}
