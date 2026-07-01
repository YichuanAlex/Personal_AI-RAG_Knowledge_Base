package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.spi.ParsedDocument;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/**
 * PDF 文档读取器 —— 使用 Apache PDFBox 提取纯文本。
 * <p>
 * 直接接受 byte[]，不再用 String/ISO-8859-1 绕行。
 * </p>
 */
public class PdfDocumentReader {

    private static final Logger log = LoggerFactory.getLogger(PdfDocumentReader.class);

    /**
     * 从 PDF 字节数组提取纯文本。
     * @param pdfBytes 原始 PDF 字节（null 或空数组返回 null）
     * @return ParsedDocument，失败时返回 null（调用方应检查并处理失败）
     */
    public ParsedDocument read(byte[] pdfBytes, String title, String uri) {
        if (pdfBytes == null || pdfBytes.length == 0) {
            log.warn("PDF bytes empty for '{}'", title);
            return null;
        }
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
                log.warn("PDF extracted empty text for '{}'", title);
                return null;
            }
            log.info("PDF reader extracted {} chars from '{}'", text.length(), title);
            return new ParsedDocument(title, text, Map.of("format", "pdf"), uri);
        } catch (ClassNotFoundException e) {
            log.warn("PDFBox not on classpath, PDF reading disabled. Add 'org.apache.pdfbox:pdfbox' dependency.");
            return null;
        } catch (Exception e) {
            log.warn("PDF parse failed for '{}': {}", title, e.getMessage());
            return null;
        }
    }
}
