package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.spi.ParsedDocument;
import com.winning.ihs.agentrt.rag.spi.RagDocumentReader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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

            Map<String, String> meta = new LinkedHashMap<>();
            meta.put("format", "pdf");
            meta.put("contentType", "application/pdf");
            meta.put("extractionMethod", "native");

            log.info("PDF reader extracted {} chars from '{}'", text.length(), docTitle);
            return new ParsedDocument(docTitle, text, meta, uri);

        } catch (ClassNotFoundException e) {
            log.warn("PDFBox not on classpath, PDF reading disabled. Add 'org.apache.pdfbox:pdfbox' dependency.");
            return null;
        } catch (Exception e) {
            log.warn("PDF parse failed for '{}': {}", docTitle, e.getMessage());
            return null;
        }
    }
}
