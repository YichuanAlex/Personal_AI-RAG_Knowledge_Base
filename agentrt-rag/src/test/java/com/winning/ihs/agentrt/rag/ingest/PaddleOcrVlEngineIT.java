package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.spi.ParsedArtifact;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * PaddleOcrVlEngine 真机集成测试。
 *
 * <p>需要 llama-server 常驻在 127.0.0.1:8127 + 真实 PDF。默认禁用。
 * 运行：mvn -pl agentrt-rag -Dtest=PaddleOcrVlEngineIT -Docr.it=1 -Docr.pdf=/path/to.pdf test</p>
 */
class PaddleOcrVlEngineIT {

    @Test
    @EnabledIfSystemProperty(named = "ocr.it", matches = "1")
    void parseRealMedicalPdf() throws Exception {
        String pdfPath = System.getProperty("ocr.pdf");
        assertNotNull(pdfPath, "需 -Docr.pdf=<path>");
        byte[] bytes = Files.readAllBytes(Path.of(pdfPath));

        PaddleOcrVlEngine engine = new PaddleOcrVlEngine(
                "http://127.0.0.1:8128", 1800, 3);
        assertTrue(engine.isAvailable(), "pipeline 服务不可达");

        long t = System.currentTimeMillis();
        ParsedArtifact art = engine.parse(bytes, "test.pdf", "application/pdf", null);
        long elapsed = System.currentTimeMillis() - t;

        assertNotEquals(ParsedArtifact.ArtifactStatus.FAILED, art.status(), art.errorMessage());
        String md = art.markdown();
        System.out.println("=== status=" + art.status() + " pages=" + art.pageCount()
                + " blocks=" + art.blocks().size() + " chars=" + md.length()
                + " elapsed=" + elapsed + "ms ===");
        System.out.println(md.substring(0, Math.min(2000, md.length())));
        assertFalse(md.isBlank(), "OCR 输出为空");
        assertTrue(md.length() > 100, "OCR 输出过短");
    }
}
