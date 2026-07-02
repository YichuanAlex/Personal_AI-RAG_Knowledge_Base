package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.spi.ParsedDocument;
import com.winning.ihs.agentrt.rag.spi.RagDocumentReader;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.safety.Safelist;
import org.jsoup.select.Elements;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * HTML / XHTML 文档读取器 —— 用 JSoup 结构化解析，保留标题/表格/列表/链接。
 *
 * <p>替代了 IngestionPipeline 中的 {@code replaceAll("<[^>]+>", " ")} 正则暴力清洗。
 * 输出 Markdown-like 结构化纯文本，便于后续 FixedSizeChunker 按标题边界切分。</p>
 *
 * <p>安全：JSoup.clean() 白名单模式，script/style/onerror 等不会进入输出。</p>
 */
public class JsoupHtmlReader implements RagDocumentReader {

    private static final Logger log = LoggerFactory.getLogger(JsoupHtmlReader.class);

    @Override
    public List<String> supportedMimeTypes() {
        return List.of("text/html", "application/xhtml+xml");
    }

    @Override
    public ParsedDocument read(byte[] rawBytes, String title, String uri) {
        if (rawBytes == null || rawBytes.length == 0) {
            log.warn("JsoupHtmlReader: empty input for '{}'", title);
            return null;
        }

        String docTitle = title != null ? title : "untitled";
        String html = new String(rawBytes, java.nio.charset.StandardCharsets.UTF_8);

        try {
            // 先用 JSoup.clean() 白名单过滤 XSS（保留基本结构标签）
            Safelist safelist = Safelist.relaxed()
                    .addTags("h1", "h2", "h3", "h4", "h5", "h6", "table", "thead",
                            "tbody", "tr", "th", "td", "caption", "colgroup", "col")
                    .removeAttributes("span", "style")
                    .removeAttributes("div", "style");

            String clean = Jsoup.clean(html, safelist);
            if (clean.isBlank()) {
                log.warn("JsoupHtmlReader: JSoup.clean() produced empty output for '{}'", docTitle);
                return null;
            }

            Document doc = Jsoup.parse(clean);
            doc.outputSettings().prettyPrint(false);

            StringBuilder sb = new StringBuilder();
            traverse(doc.body(), sb);

            String text = sb.toString().replaceAll("\\n{4,}", "\n\n\n").trim();
            if (text.isEmpty()) {
                log.warn("JsoupHtmlReader: structured output empty for '{}'", docTitle);
                return null;
            }

            Map<String, String> meta = new LinkedHashMap<>();
            meta.put("format", "html");
            meta.put("contentType", "text/html");
            meta.put("extractionMethod", "native");

            // 提取 title
            String pageTitle = doc.title();
            if (pageTitle != null && !pageTitle.isBlank() && "untitled".equals(docTitle)) {
                docTitle = pageTitle;
            }

            log.info("JsoupHtmlReader: extracted {} chars from '{}'", text.length(), docTitle);
            return new ParsedDocument(docTitle, text, meta, uri);

        } catch (Exception e) {
            log.warn("JsoupHtmlReader: parse failed for '{}': {}", docTitle, e.getMessage());
            return null;
        }
    }

    /** 递归遍历 DOM 节点树，输出结构化 Markdown-like 文本。 */
    private void traverse(Element el, StringBuilder sb) {
        if (el == null) return;

        String tag = el.normalName();

        // 块级标题
        if (tag.matches("h[1-6]")) {
            int level = tag.charAt(1) - '0';
            sb.append("\n\n").append("#".repeat(level)).append(" ").append(el.text()).append("\n\n");
            return;
        }

        // 表格 → Markdown table
        if ("table".equals(tag)) {
            tableToMarkdown(el, sb);
            return;
        }

        // 无序列表
        if ("ul".equals(tag)) {
            for (Element li : el.children()) {
                if ("li".equals(li.normalName())) {
                    sb.append("\n- ").append(listItemText(li)).append("\n");
                }
            }
            sb.append("\n");
            return;
        }

        // 有序列表
        if ("ol".equals(tag)) {
            int idx = 1;
            for (Element li : el.children()) {
                if ("li".equals(li.normalName())) {
                    sb.append("\n").append(idx++).append(". ").append(listItemText(li)).append("\n");
                }
            }
            sb.append("\n");
            return;
        }

        // 链接
        if ("a".equals(tag)) {
            String href = el.attr("href");
            String linkText = el.text().isBlank() ? href : el.text();
            if (href != null && !href.isBlank() && !href.equals(linkText)) {
                sb.append("[").append(linkText).append("](").append(href).append(")");
            } else {
                sb.append(linkText);
            }
            return;
        }

        // 内联格式
        if ("strong".equals(tag) || "b".equals(tag)) {
            sb.append("**").append(el.text()).append("**");
            return;
        }
        if ("em".equals(tag) || "i".equals(tag)) {
            sb.append("*").append(el.text()).append("*");
            return;
        }
        if ("code".equals(tag)) {
            sb.append("`").append(el.text()).append("`");
            return;
        }

        // 段落/div/块级 → 换行分隔
        if (tag.matches("p|div|section|article|main|header|footer|blockquote|pre|br|hr")) {
            for (Node child : el.childNodes()) {
                if (child instanceof TextNode) {
                    String t = ((TextNode) child).text().trim();
                    if (!t.isEmpty()) sb.append(t);
                } else if (child instanceof Element) {
                    traverse((Element) child, sb);
                }
            }
            sb.append("\n\n");
            return;
        }

        // 默认：递归子节点
        for (Node child : el.childNodes()) {
            if (child instanceof TextNode) {
                String t = ((TextNode) child).text();
                if (!t.isBlank()) sb.append(t).append(" ");
            } else if (child instanceof Element) {
                traverse((Element) child, sb);
            }
        }
    }

    /** 将 HTML table 转为 Markdown table。 */
    private void tableToMarkdown(Element table, StringBuilder sb) {
        Elements rows = table.select("tr");
        if (rows.isEmpty()) return;

        int cols = maxCols(rows);
        if (cols == 0) return;

        sb.append("\n\n");

        for (int i = 0; i < rows.size(); i++) {
            Element row = rows.get(i);
            Elements cells = row.select("th, td");
            sb.append("| ");
            for (int j = 0; j < cols; j++) {
                String cell = j < cells.size() ? cells.get(j).text().replace("|", "\\|").trim() : "";
                sb.append(cell).append(" | ");
            }
            sb.append("\n");

            // 表头后加分界线
            if (i == 0 && row.select("th").size() > 0) {
                sb.append("| ");
                for (int j = 0; j < cols; j++) {
                    sb.append("--- | ");
                }
                sb.append("\n");
            }
        }
        sb.append("\n");
    }

    private int maxCols(Elements rows) {
        int max = 0;
        for (Element row : rows) {
            int c = row.select("th, td").size();
            if (c > max) max = c;
        }
        return max;
    }

    /** 获取列表项文本（去除嵌套标签，保留纯文本）。 */
    private String listItemText(Element li) {
        StringBuilder sb = new StringBuilder();
        for (Node child : li.childNodes()) {
            if (child instanceof TextNode) {
                sb.append(((TextNode) child).text());
            } else if (child instanceof Element) {
                Element c = (Element) child;
                String tag = c.normalName();
                if ("a".equals(tag)) {
                    sb.append(c.text());
                } else if ("strong".equals(tag) || "b".equals(tag)) {
                    sb.append("**").append(c.text()).append("**");
                } else if ("em".equals(tag) || "i".equals(tag)) {
                    sb.append("*").append(c.text()).append("*");
                } else {
                    sb.append(c.text());
                }
            }
        }
        return sb.toString().trim();
    }
}
