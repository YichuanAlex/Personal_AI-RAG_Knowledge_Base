package com.winning.ihs.agentrt.rag.golden;

import com.fasterxml.jackson.databind.JsonNode;
import com.winning.ihs.agentrt.rag.golden.ParseInspectionRunLoader.CropTextPair;
import com.winning.ihs.agentrt.rag.golden.ParseInspectionRunLoader.InspectionDocument;
import com.winning.ihs.agentrt.rag.golden.ParseInspectionRunLoader.ParseInspectionRun;
import com.winning.ihs.agentrt.rag.golden.ParseInspectionRunLoader.VisualAsset;
import com.winning.ihs.agentrt.rag.spi.DocumentBlock;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public class ParseInspectionReportWriter {

    public void write(Path outputDir, ParseInspectionRun run) throws IOException {
        Files.createDirectories(outputDir.resolve("docs"));
        for (InspectionDocument doc : run.documents()) {
            Files.writeString(outputDir.resolve("docs").resolve(slug(doc.docId()) + ".html"), documentHtml(run, doc));
        }
        Files.writeString(outputDir.resolve("index.html"), indexHtml(run));
    }

    private String indexHtml(ParseInspectionRun run) {
        List<InspectionDocument> docs = new ArrayList<>(run.documents());
        docs.sort(Comparator.comparing(ParseInspectionReportWriter::hasSilentLoss).reversed()
                .thenComparing(InspectionDocument::docId));
        StringBuilder rows = new StringBuilder();
        for (InspectionDocument doc : docs) {
            rows.append("<tr class=\"").append(hasSilentLoss(doc) ? "risk-silent-loss" : "").append("\">")
                    .append(td(a("docs/" + slug(doc.docId()) + ".html", doc.docId())))
                    .append(td(hasSilentLoss(doc) ? "SILENT_LOSS" : status(doc)))
                    .append(td(metric(doc.score() == null ? null : doc.score().anchorHitRate())))
                    .append(td(metric(doc.score() == null ? null : doc.score().readingOrderNed())))
                    .append(td(metric(doc.score() == null ? null : doc.score().tableTeds())))
                    .append(td(doc.score() == null ? "MISSING_SCORE" : String.valueOf(doc.score().droppedRegionCount())))
                    .append(td(String.join(", ", doc.missingStates())))
                    .append("</tr>");
        }
        return shell("Parse Inspection " + escape(run.runId()), """
                <section class="toolbar">
                  <h1>Parse Inspection</h1>
                  <input id="q" placeholder="filter doc/status/missing" oninput="filterRows()">
                </section>
                <section class="panel">
                  <table id="docs">
                    <thead><tr><th>docId</th><th>status</th><th>anchorHitRate</th><th>reading_order_NED</th><th>table_TEDS</th><th>droppedRegionCount</th><th>missing</th></tr></thead>
                    <tbody>""" + rows + """
                    </tbody>
                  </table>
                </section>
                """);
    }

    private String documentHtml(ParseInspectionRun run, InspectionDocument doc) {
        String extracted = extractedText(doc);
        StringBuilder anchors = new StringBuilder();
        for (GoldenDocument.PageAnnotation page : safePages(doc.golden())) {
            if (page.getTextAnchors() == null) continue;
            for (GoldenDocument.TextAnchor anchor : page.getTextAnchors()) {
                if (!"must_contain".equals(anchor.getType())) continue;
                boolean hit = extracted.contains(anchor.getValue());
                anchors.append("<tr class=\"").append(hit ? "hit" : "miss").append("\">")
                        .append(td("p" + anchor.getPage()))
                        .append(td(anchor.getValue()))
                        .append(td(hit ? "HIT" : "MISS"))
                        .append(td(anchor.getReason()))
                        .append("</tr>");
            }
        }

        StringBuilder orderRows = new StringBuilder();
        int maxPages = Math.max(safePages(doc.golden()).size(), predictedPages(doc).size());
        for (int i = 0; i < maxPages; i++) {
            GoldenDocument.PageAnnotation page = i < safePages(doc.golden()).size() ? safePages(doc.golden()).get(i) : null;
            orderRows.append("<tr>")
                    .append(td(page == null ? "" : "p" + page.getPage()))
                    .append(td(page == null || page.getReadingOrder() == null ? "" : String.join(" > ", page.getReadingOrder())))
                    .append(td(i < predictedPages(doc).size() ? String.join(" > ", predictedPages(doc).get(i)) : ""))
                    .append("</tr>");
        }

        StringBuilder cropRows = new StringBuilder();
        for (CropTextPair pair : doc.s5Pairs()) {
            cropRows.append("<tr>")
                    .append(td(img(pair.crop())))
                    .append(td("<pre>" + escape(pair.text()) + "</pre>"))
                    .append("</tr>");
        }
        if (doc.s5Pairs().isEmpty()) cropRows.append("<tr>").append(td("MISSING_S5_PAIRS", 2)).append("</tr>");

        StringBuilder s4 = new StringBuilder();
        for (VisualAsset asset : doc.s4Crops()) s4.append(img(asset));
        if (s4.isEmpty()) s4.append("<span class=\"missing\">MISSING_S4_CROPS</span>");

        String visual = "<div class=\"visual-grid\"><div><h3>Page</h3>" + gallery(doc.pageImages(), "MISSING_PAGE_IMAGE")
                + "</div><div><h3>S2 Overlay</h3>" + gallery(doc.overlays(), "MISSING_OVERLAY_IMAGE") + "</div></div>";

        return shell(escape(doc.docId()), """
                <section class="toolbar">
                  <h1>""" + escape(doc.docId()) + """
                  </h1>
                  <a href="../index.html">index</a>
                </section>
                <section class="metrics">
                  <div><b>anchorHitRate</b><span>""" + metric(doc.score() == null ? null : doc.score().anchorHitRate()) + """
                  </span></div>
                  <div><b>reading_order_NED</b><span>""" + metric(doc.score() == null ? null : doc.score().readingOrderNed()) + """
                  </span></div>
                  <div><b>table_TEDS</b><span>""" + metric(doc.score() == null ? null : doc.score().tableTeds()) + """
                  </span></div>
                  <div><b>droppedRegionCount</b><span>""" + (doc.score() == null ? "MISSING_SCORE" : doc.score().droppedRegionCount()) + """
                  </span></div>
                </section>
                <section class="panel"><h2>Visual Stages</h2>""" + visual + """
                <h3>S4 Crops</h3><div class="thumbs">""" + s4 + """
                </div></section>
                <section class="panel"><h2>S5 Crop Text</h2><table><tbody>""" + cropRows + """
                </tbody></table></section>
                <section class="panel"><h2>Golden must_contain</h2><table><thead><tr><th>page</th><th>anchor</th><th>status</th><th>reason</th></tr></thead><tbody>""" + anchors + """
                </tbody></table></section>
                <section class="panel"><h2>Reading Order</h2><table><thead><tr><th>page</th><th>golden</th><th>predicted</th></tr></thead><tbody>""" + orderRows + """
                </tbody></table></section>
                <section class="panel"><h2>Conservation Ledger</h2>""" + ledger(doc) + """
                </section>
                <section class="panel"><h2>Missing / Warnings</h2><pre>""" + escape(String.join("\n", doc.missingStates())) + "\n" + escape(String.join("\n", doc.warnings())) + """
                </pre></section>
                <section class="panel"><h2>Parsed Markdown</h2><pre>""" + escape(doc.parsedMarkdown()) + """
                </pre></section>
                """);
    }

    private static List<GoldenDocument.PageAnnotation> safePages(GoldenDocument golden) {
        return golden == null || golden.getPages() == null ? List.of() : golden.getPages();
    }

    private static List<List<String>> predictedPages(InspectionDocument doc) {
        return doc.blocks().stream()
                .sorted(Comparator.comparingInt(DocumentBlock::pageNumber).thenComparingInt(DocumentBlock::order))
                .collect(ArrayList<List<String>>::new, (pages, block) -> {
                    while (pages.size() < Math.max(1, block.pageNumber())) pages.add(new ArrayList<>());
                    pages.get(Math.max(0, block.pageNumber() - 1)).add(label(block.type()));
                }, ArrayList::addAll);
    }

    private static String label(DocumentBlock.BlockType type) {
        if (type == null) return "text";
        return switch (type) {
            case HEADING -> "title";
            case TABLE -> "table";
            case IMAGE -> "figure";
            case EQUATION -> "formula";
            default -> "text";
        };
    }

    private static String extractedText(InspectionDocument doc) {
        StringBuilder sb = new StringBuilder(doc.parsedMarkdown() == null ? "" : doc.parsedMarkdown()).append('\n');
        for (DocumentBlock block : doc.blocks()) {
            if (block.text() != null) sb.append(block.text()).append('\n');
            if (block.markdown() != null) sb.append(block.markdown()).append('\n');
        }
        for (CropTextPair pair : doc.s5Pairs()) sb.append(pair.text()).append('\n');
        return sb.toString();
    }

    private static String ledger(InspectionDocument doc) {
        JsonNode ledger = doc.ledgerJson();
        if (ledger == null) return "<span class=\"missing\">MISSING_LEDGER_JSON</span>";
        String detected = value(ledger, "detected");
        String recognized = value(ledger, "recognized");
        String dropped = value(ledger, "dropped");
        return "<table><tbody><tr>" + th("detected") + th("recognized") + th("dropped") + "</tr><tr>"
                + td(detected) + td(recognized) + td(dropped) + "</tr></tbody></table><pre>" + escape(ledger.toPrettyString()) + "</pre>";
    }

    private static String value(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null ? "MISSING_" + field.toUpperCase(Locale.ROOT) : value.asText();
    }

    private static boolean hasSilentLoss(InspectionDocument doc) {
        return doc.ledgerJson() != null && doc.ledgerJson().toString().toUpperCase(Locale.ROOT).contains("SILENT_LOSS");
    }

    private static String status(InspectionDocument doc) {
        if (doc.score() == null) return "MISSING_SCORE";
        return doc.score().gateStatus().name();
    }

    private static String gallery(List<VisualAsset> assets, String missing) {
        if (assets.isEmpty()) return "<span class=\"missing\">" + missing + "</span>";
        StringBuilder sb = new StringBuilder("<div class=\"thumbs\">");
        for (VisualAsset asset : assets) sb.append(img(asset));
        return sb.append("</div>").toString();
    }

    private static String img(VisualAsset asset) {
        String uri = asset.path().toUri().toString();
        return "<a href=\"" + attr(uri) + "\"><img src=\"" + attr(uri) + "\" alt=\"" + attr(asset.label()) + "\"></a>";
    }

    private static String shell(String title, String body) {
        return """
                <!doctype html><html lang="zh-CN"><head><meta charset="utf-8"><title>""" + title + """
                </title><style>
                :root{color-scheme:dark;background:#111;color:#e8e8e8;font:13px/1.45 ui-monospace,SFMono-Regular,Menlo,Consolas,monospace}body{margin:0;background:#111;color:#e8e8e8}a{color:#8ab4ff}.toolbar{position:sticky;top:0;z-index:2;display:flex;gap:16px;align-items:center;padding:12px 16px;background:#181818;border-bottom:1px solid #333}.toolbar h1{font-size:18px;margin:0}input{background:#101010;color:#eee;border:1px solid #444;padding:8px;width:360px}.panel{margin:12px 16px;padding:12px;border:1px solid #333;background:#171717}.metrics{display:grid;grid-template-columns:repeat(4,minmax(0,1fr));gap:8px;margin:12px 16px}.metrics div{border:1px solid #333;background:#171717;padding:10px}.metrics b{display:block;color:#aaa}.metrics span{font-size:20px}table{width:100%;border-collapse:collapse}th,td{border:1px solid #333;padding:6px;vertical-align:top;text-align:left}th{background:#202020;color:#aaa}pre{white-space:pre-wrap;word-break:break-word;max-height:360px;overflow:auto;background:#101010;border:1px solid #333;padding:8px}.risk-silent-loss{background:#3b1111;color:#ffd7d7}.hit{background:#102416}.miss{background:#351212}.missing{color:#ffb86b}.visual-grid{display:grid;grid-template-columns:1fr 1fr;gap:12px}.thumbs{display:flex;flex-wrap:wrap;gap:8px}.thumbs img,.visual-grid img{max-width:260px;max-height:220px;border:1px solid #444;background:#000}h2{margin:0 0 8px;font-size:15px}h3{font-size:13px;color:#aaa}
                </style><script>function filterRows(){const q=document.getElementById('q').value.toLowerCase();document.querySelectorAll('#docs tbody tr').forEach(r=>r.style.display=r.innerText.toLowerCase().includes(q)?'':'none')}</script></head><body>""" + body + "</body></html>";
    }

    private static String metric(Double value) {
        return value == null ? "MISSING_SCORE" : String.format(Locale.ROOT, "%.4f", value);
    }

    private static String td(String value) { return "<td>" + escape(value) + "</td>"; }

    private static String td(String value, int colspan) { return "<td colspan=\"" + colspan + "\">" + escape(value) + "</td>"; }

    private static String th(String value) { return "<th>" + escape(value) + "</th>"; }

    private static String a(String href, String text) { return "<a href=\"" + attr(href) + "\">" + escape(text) + "</a>"; }

    private static String slug(String input) {
        return input == null ? "unknown" : input.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    private static String attr(String input) { return escape(input).replace("\"", "&quot;"); }

    private static String escape(String input) {
        if (input == null) return "";
        return input.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
