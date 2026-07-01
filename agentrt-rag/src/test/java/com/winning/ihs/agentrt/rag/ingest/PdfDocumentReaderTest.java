package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.spi.ParsedDocument;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * PdfDocumentReader 测试。
 * 验证：真实 PDF 成功解析、无效字节 refusal、空字节 refusal。
 */
class PdfDocumentReaderTest {

    private final PdfDocumentReader reader = new PdfDocumentReader();

    /** 最小合法 PDF（含可见文本）。 */
    private static byte[] minimalPdf() {
        String text = "Hello PDF Test Document";
        String pdf = "%PDF-1.4\n" +
                "1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n" +
                "2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n" +
                "3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents 4 0 R >> endobj\n" +
                "4 0 obj << /Length " + (44 + text.length()) + " >>\n" +
                "stream\n" +
                "BT /F1 24 Tf 100 700 Td (" + text + ") Tj ET\n" +
                "endstream\n" +
                "endobj\n" +
                "xref\n0 5\n0000000000 65535 f \n0000000009 00000 n \n0000000058 00000 n \n0000000115 00000 n \n0000000200 00000 n \n" +
                "trailer << /Size 5 /Root 1 0 R >>\n" +
                "startxref\n" + (280 + text.length()) + "\n%%EOF";
        return pdf.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    @Test
    void shouldParseRealPdf() {
        byte[] pdfBytes = minimalPdf();
        ParsedDocument result = reader.read(pdfBytes, "test.pdf", "/docs/test.pdf");
        assertThat(result).isNotNull();
        assertThat(result.content()).contains("Hello PDF Test Document");
        assertThat(result.metadata()).containsEntry("format", "pdf");
    }

    @Test
    void shouldReturnNullForInvalidPdfBytes() {
        ParsedDocument result = reader.read("not a pdf".getBytes(), "test.pdf", "/docs/test.pdf");
        assertThat(result).isNull();
    }

    @Test
    void shouldReturnNullForEmptyBytes() {
        ParsedDocument result = reader.read(new byte[0], "empty.pdf", "/docs/empty.pdf");
        assertThat(result).isNull();
    }

    @Test
    void shouldReturnNullForNullBytes() {
        ParsedDocument result = reader.read(null, "null.pdf", "/docs/null.pdf");
        assertThat(result).isNull();
    }
}
