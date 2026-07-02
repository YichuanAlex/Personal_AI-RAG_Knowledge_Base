package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.spi.ParsedDocument;
import com.winning.ihs.agentrt.rag.spi.RagDocumentReader;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.metadata.TikaCoreProperties;
import org.apache.tika.parser.AutoDetectParser;
import org.apache.tika.parser.ParseContext;
import org.apache.tika.sax.BodyContentHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tika universal document reader - default fallback, covers 1000+ formats.
 *
 * <p>Registered as wildcard fallback in ReaderRegistry.
 * Specialized readers (JSoup/PDFBox/POI) take priority over Tika.</p>
 *
 * <p>Safety:</p>
 * <ul>
 *   <li>Rejects files larger than 50MB</li>
 *   <li>Truncates extracted text at 1M chars (with WARN)</li>
 *   <li>Never throws - returns null on failure</li>
 * </ul>
 */
public class TikaDocumentReader implements RagDocumentReader {

    private static final Logger log = LoggerFactory.getLogger(TikaDocumentReader.class);

    /** 大文件阈值（字节）——超过此大小拒绝解析。 */
    static final long MAX_FILE_BYTES = 50L * 1024 * 1024;  // 50MB

    /** 文本截断阈值（字符数）——超过此值截断并 WARN。Tika 内部无限制用 BodyContentHandler(-1)。 */
    static final int MAX_TEXT_CHARS = 1_000_000;

    @Override
    public List<String> supportedMimeTypes() {
        // 通配符：兜底所有未注册的 MIME 类型
        return List.of("*/*");
    }

    @Override
    public ParsedDocument read(byte[] rawBytes, String title, String uri) {
        if (rawBytes == null || rawBytes.length == 0) {
            log.warn("Tika: empty input for '{}'", title);
            return null;
        }

        // 大文件保护
        if (rawBytes.length > MAX_FILE_BYTES) {
            log.warn("Tika: file too large ({} bytes, max={}) for '{}'",
                    rawBytes.length, MAX_FILE_BYTES, title);
            return null;
        }

        String docTitle = title != null ? title : "untitled";
        Metadata metadata = new Metadata();
        if (uri != null) {
            metadata.set("resourceName", uri);
        }

        try (InputStream in = new ByteArrayInputStream(rawBytes)) {
            AutoDetectParser parser = new AutoDetectParser();
            BodyContentHandler handler = new BodyContentHandler(-1);  // 无截断，我们在外部限长
            ParseContext context = new ParseContext();

            parser.parse(in, handler, metadata, context);

            String text = handler.toString();
            if (text == null || text.isBlank()) {
                log.warn("Tika: extracted empty text for '{}'", docTitle);
                return null;
            }

            // 文本截断保护
            if (text.length() > MAX_TEXT_CHARS) {
                log.warn("Tika: text truncated from {} to {} chars for '{}'",
                        text.length(), MAX_TEXT_CHARS, docTitle);
                text = text.substring(0, MAX_TEXT_CHARS);
            }

            // 提取元数据
            Map<String, String> parsedMeta = new LinkedHashMap<>();
            parsedMeta.put("format", detectFormat(metadata));
            String contentType = metadata.get("Content-Type");
            if (contentType != null) parsedMeta.put("contentType", contentType);
            String author = metadata.get("Author");
            if (author != null) parsedMeta.put("author", author);
            String creationDate = metadata.get(TikaCoreProperties.CREATED);
            if (creationDate != null) parsedMeta.put("creationDate", creationDate);
            parsedMeta.put("extractionMethod", "native");

            log.info("Tika: extracted {} chars from '{}' (format={})",
                    text.length(), docTitle, parsedMeta.get("format"));

            return new ParsedDocument(docTitle, text, parsedMeta, uri);

        } catch (Exception e) {
            log.warn("Tika: parse failed for '{}': {}", docTitle, e.getMessage());
            return null;
        }
    }

    /** 从 Tika 元数据推断格式标识。 */
    private String detectFormat(Metadata metadata) {
        String contentType = metadata.get(Metadata.CONTENT_TYPE);
        if (contentType != null) {
            // application/vnd.openxmlformats-officedocument.wordprocessingml.document → docx
            if (contentType.contains("wordprocessingml")) return "docx";
            if (contentType.contains("spreadsheetml")) return "xlsx";
            if (contentType.contains("presentationml")) return "pptx";
            if (contentType.contains("pdf")) return "pdf";
            if (contentType.contains("html")) return "html";
            if (contentType.contains("epub")) return "epub";
            if (contentType.contains("csv")) return "csv";
            if (contentType.contains("xml")) return "xml";
            if (contentType.contains("rtf")) return "rtf";
        }
        // 回退到 Content-Type 自身
        return contentType != null ? contentType : "unknown";
    }
}
