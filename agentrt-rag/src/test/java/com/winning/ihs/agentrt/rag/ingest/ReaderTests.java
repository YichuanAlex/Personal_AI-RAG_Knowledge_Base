package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.spi.ParsedDocument;
import com.winning.ihs.agentrt.rag.spi.RagDocumentReader;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 真实 Reader 专项测试 —— 用 fixture 文件验证解析质量。
 */
@DisplayName("Reader 专项测试（真实 fixture）")
class ReaderTests {

    private static final String FIXTURE_DIR = "src/test/resources/fixtures";

    private static byte[] readFixture(String name) {
        try {
            return Files.readAllBytes(Paths.get(FIXTURE_DIR, name));
        } catch (IOException e) {
            throw new RuntimeException("Missing fixture: " + name, e);
        }
    }

    // ── TikaDocumentReader ──────────────────────────────────────────

    @Nested
    @DisplayName("TikaDocumentReader")
    class TikaTests {
        private final TikaDocumentReader reader = new TikaDocumentReader();

        @Test
        @DisplayName("DOCX 解析成功，提取标题+表格文本")
        void parseDocx() {
            ParsedDocument doc = reader.read(readFixture("medical-record.docx"), "病历", "test.docx");
            assertNotNull(doc, "DOCX should parse");
            assertNotNull(doc.content(), "content should not be null");
            assertTrue(doc.content().contains("病历摘要"), "should contain heading text: 病历摘要");
            assertTrue(doc.content().contains("张三"), "should contain body text: 张三");
            assertTrue(doc.content().contains("血糖"), "should contain table cell: 血糖");
            assertEquals("病历", doc.title());
        }

        @Test
        @DisplayName("XLSX 解析成功，提取单元格文本")
        void parseXlsx() {
            ParsedDocument doc = reader.read(readFixture("lab-data.xlsx"), "检验数据", "test.xlsx");
            assertNotNull(doc, "XLSX should parse");
            assertNotNull(doc.content(), "content should not be null");
            assertTrue(doc.content().contains("白细胞"), "should contain 白细胞");
            assertTrue(doc.content().contains("6.5"), "should contain value 6.5");
        }

        @Test
        @DisplayName("HTML 解析成功，提取文本")
        void parseHtml() {
            ParsedDocument doc = reader.read(readFixture("medical-report.html"), "报告", "test.html");
            assertNotNull(doc, "HTML should parse");
            assertNotNull(doc.content(), "content should not be null");
            assertTrue(doc.content().contains("血常规检验报告"), "should contain title");
            assertTrue(doc.content().contains("白细胞"), "should contain table text");
        }

        @Test
        @DisplayName("PPTX — 损坏/最小化文件返回 null（不崩坏）")
        void parsePptxMinimal() {
            // 最小 PPTX 缺少 slideMasters/theme，Tika OOXMLParser 无法解析 → 返回 null
            ParsedDocument doc = reader.read(readFixture("mdt-discussion.pptx"), "MDT讨论", "test.pptx");
            assertNull(doc, "minimal PPTX without slideMasters/theme should return null");
        }

        @Test
        @DisplayName("CSV 解析成功")
        void parseCsv() {
            ParsedDocument doc = reader.read(readFixture("lab-results.csv"), "检验结果", "test.csv");
            assertNotNull(doc, "CSV should parse");
            assertNotNull(doc.content(), "content should not be null");
            assertTrue(doc.content().contains("白细胞"), "should contain 白细胞");
        }

        @Test
        @DisplayName("空字节返回 null")
        void emptyBytesReturnsNull() {
            assertNull(reader.read(new byte[0], "empty", "empty.pdf"));
        }

        @Test
        @DisplayName("null 字节返回 null")
        void nullBytesReturnsNull() {
            assertNull(reader.read(null, "null", "null.pdf"));
        }
    }

    // ── JsoupHtmlReader ────────────────────────────────────────────

    @Nested
    @DisplayName("JsoupHtmlReader")
    class JsoupTests {
        private final JsoupHtmlReader reader = new JsoupHtmlReader();

        @Test
        @DisplayName("HTML 标题层级保留为 Markdown heading")
        void headingsToMarkdown() {
            String html = "<html><body><h1>一、主标题</h1><h2>1.1 子标题</h2><p>正文</p></body></html>";
            ParsedDocument doc = reader.read(html.getBytes(), "测试", "test.html");
            assertNotNull(doc);
            assertTrue(doc.content().contains("# 一、主标题"), "h1 → # heading");
            assertTrue(doc.content().contains("## 1.1 子标题"), "h2 → ## heading");
            assertTrue(doc.content().contains("正文"), "paragraph preserved");
        }

        @Test
        @DisplayName("HTML 表格转为 Markdown table")
        void tableToMarkdown() {
            String html = "<html><body><table>" +
                    "<thead><tr><th>项目</th><th>结果</th></tr></thead>" +
                    "<tbody><tr><td>血糖</td><td>5.6</td></tr></tbody>" +
                    "</table></body></html>";
            ParsedDocument doc = reader.read(html.getBytes(), "表格测试", "test.html");
            assertNotNull(doc);
            String content = doc.content();
            assertTrue(content.contains("| 项目 | 结果 |"), "should have header row");
            assertTrue(content.contains("| 血糖 | 5.6 |"), "should have data row");
        }

        @Test
        @DisplayName("有序/无序列表转为 Markdown list")
        void listsToMarkdown() {
            String html = "<html><body><ul><li>项目A</li><li>项目B</li></ul>" +
                    "<ol><li>第一</li><li>第二</li></ol></body></html>";
            ParsedDocument doc = reader.read(html.getBytes(), "列表测试", "test.html");
            assertNotNull(doc);
            String content = doc.content();
            assertTrue(content.contains("- 项目A"), "ul → - item");
            assertTrue(content.contains("- 项目B"), "ul → - item");
            assertTrue(content.contains("1. 第一"), "ol → numbered");
            assertTrue(content.contains("2. 第二"), "ol → numbered");
        }

        @Test
        @DisplayName("script 和 style 标签内容被剥离")
        void noScriptOrStyle() {
            String html = "<html><head><style>body{color:red}</style></head>" +
                    "<body><p>可见文本</p><script>alert('xss')</script></body></html>";
            ParsedDocument doc = reader.read(html.getBytes(), "XSS测试", "test.html");
            assertNotNull(doc);
            String content = doc.content();
            assertTrue(content.contains("可见文本"), "visible text preserved");
            assertFalse(content.contains("body{color:red}"), "style content stripped");
            assertFalse(content.contains("alert"), "script content stripped");
        }

        @Test
        @DisplayName("真实 HTML fixture 解析完整")
        void realHtmlFixture() {
            ParsedDocument doc = reader.read(readFixture("medical-report.html"), "报告", "test.html");
            assertNotNull(doc);
            String content = doc.content();
            assertTrue(content.contains("# 血常规检验报告"), "h1 preserved");
            assertTrue(content.contains("## 诊断意见"), "h2 preserved");
            assertTrue(content.contains("| 项目 | 结果 | 参考范围 |"), "table header");
            assertTrue(content.contains("| 白细胞 | 6.5 | 3.5-9.5 |"), "table row");
            assertTrue(content.contains("- 建议定期复查"), "ul item");
            assertFalse(content.contains("console.log"), "script stripped");
            assertFalse(content.contains("body{color:red}"), "style stripped");
        }

        @Test
        @DisplayName("空 HTML 返回 null（无有效内容）")
        void emptyHtml() {
            ParsedDocument doc = reader.read("<html></html>".getBytes(), "空", "empty.html");
            // JsoupHtmlReader filters out documents with only whitespace
            assertNull(doc);
        }

        @Test
        @DisplayName("null 字节返回 null")
        void nullBytesReturnsNull() {
            assertNull(reader.read(null, "null", "null.html"));
        }
    }

    // ── PoiDocxReader ──────────────────────────────────────────────

    @Nested
    @DisplayName("PoiDocxReader")
    class DocxTests {
        private final PoiDocxReader reader = new PoiDocxReader();

        @Test
        @DisplayName("真实 DOCX fixture 解析：标题+表格+段落")
        void realDocxFixture() {
            ParsedDocument doc = reader.read(readFixture("medical-record.docx"), "病历", "test.docx");
            assertNotNull(doc, "DOCX should parse");
            String content = doc.content();
            assertTrue(content.contains("病历摘要"), "should contain heading1: 病历摘要");
            assertTrue(content.contains("检查项目"), "should contain heading2: 检查项目");
            assertTrue(content.contains("张三"), "should contain body: 张三");
            assertTrue(content.contains("| 项目 | 结果 |"), "should contain table header");
            assertTrue(content.contains("| 血糖 | 5.6 |"), "should contain table row");
            assertTrue(content.contains("诊断"), "should contain final paragraph");
            assertEquals("docx", doc.metadata().get("format"), "metadata format should be docx");
        }

        @Test
        @DisplayName("空 DOCX 字节返回 null")
        void emptyDocxReturnsNull() {
            assertNull(reader.read(new byte[0], "empty", "empty.docx"));
        }

        @Test
        @DisplayName("非 ZIP 字节返回 null（不崩溃）")
        void invalidDocxReturnsNull() {
            assertNull(reader.read("not a zip file".getBytes(), "bad", "bad.docx"));
        }
    }

    // ── PoiXlsxReader ──────────────────────────────────────────────

    @Nested
    @DisplayName("PoiXlsxReader")
    class XlsxTests {
        private final PoiXlsxReader reader = new PoiXlsxReader();

        @Test
        @DisplayName("真实 XLSX fixture 解析：Sheet 表格")
        void realXlsxFixture() {
            ParsedDocument doc = reader.read(readFixture("lab-data.xlsx"), "检验数据", "test.xlsx");
            assertNotNull(doc, "XLSX should parse");
            String content = doc.content();
            assertTrue(content.contains("检验数据"), "should contain sheet name");
            assertTrue(content.contains("| 项目 | 结果 |"), "should contain table header");
            assertTrue(content.contains("| 白细胞 | 6.5 |"), "should contain data row with value");
        }

        @Test
        @DisplayName("空 XLSX 字节返回 null")
        void emptyXlsxReturnsNull() {
            assertNull(reader.read(new byte[0], "empty", "empty.xlsx"));
        }
    }

    // ── PoiPptxReader ──────────────────────────────────────────────

    @Nested
    @DisplayName("PoiPptxReader")
    class PptxTests {
        private final PoiPptxReader reader = new PoiPptxReader();

        @Test
        @DisplayName("PPTX — 损坏/最小化文件返回 null（不崩坏）")
        void minimalPptxReturnsNull() {
            // 最小 PPTX 缺少 slideMasters/theme，POI XMLSlideShow 无法解析 → 返回 null
            assertNull(reader.read(readFixture("mdt-discussion.pptx"), "MDT讨论", "test.pptx"));
        }

        @Test
        @DisplayName("空 PPTX 字节返回 null")
        void emptyPptxReturnsNull() {
            assertNull(reader.read(new byte[0], "empty", "empty.pptx"));
        }

        @Test
        @DisplayName("非 ZIP 字节返回 null")
        void invalidPptxReturnsNull() {
            assertNull(reader.read("not a pptx".getBytes(), "bad", "bad.pptx"));
        }
    }

    // ── ReaderRegistry ─────────────────────────────────────────────

    @Nested
    @DisplayName("ReaderRegistry")
    class RegistryTests {
        @Test
        @DisplayName("MIME 精确匹配 → 专项 Reader")
        void exactMimeMatch() {
            ReaderRegistry registry = new ReaderRegistry();
            registry.register(new JsoupHtmlReader());
            registry.register(new PoiDocxReader());
            registry.register(new TikaDocumentReader());

            RagDocumentReader r = registry.resolve("text/html");
            assertTrue(r instanceof JsoupHtmlReader, "HTML should use JsoupHtmlReader");
        }

        @Test
        @DisplayName("未知 MIME → Tika 兜底")
        void unknownMimeFallback() {
            ReaderRegistry registry = new ReaderRegistry();
            registry.register(new JsoupHtmlReader());
            registry.register(new TikaDocumentReader());

            RagDocumentReader r = registry.resolve("application/epub+zip");
            assertTrue(r instanceof TikaDocumentReader, "EPUB should fall back to Tika");
        }

        @Test
        @DisplayName("无 */* 兜底 → 返回 null")
        void noFallbackReturnsNull() {
            ReaderRegistry registry = new ReaderRegistry();
            registry.register(new JsoupHtmlReader());
            // 没有注册 Tika 兜底

            RagDocumentReader r = registry.resolve("application/epub+zip");
            assertNull(r, "no matching reader and no wildcard → null");
        }

        @Test
        @DisplayName("同一 MIME 先注册先得")
        void firstRegisteredWins() {
            ReaderRegistry registry = new ReaderRegistry();
            JsoupHtmlReader html = new JsoupHtmlReader();
            registry.register(html);
            registry.register(new TikaDocumentReader()); // also handles text/html

            RagDocumentReader r = registry.resolve("text/html");
            assertSame(html, r, "first registered wins, not overwritten");
        }

        @Test
        @DisplayName("DOCX → PoiDocxReader 优先于 Tika")
        void docxUsesPoiReader() {
            ReaderRegistry registry = new ReaderRegistry();
            registry.register(new PoiDocxReader());
            registry.register(new TikaDocumentReader());

            RagDocumentReader r = registry.resolve(
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document");
            assertTrue(r instanceof PoiDocxReader, "DOCX should use PoiDocxReader");
        }
    }
}
