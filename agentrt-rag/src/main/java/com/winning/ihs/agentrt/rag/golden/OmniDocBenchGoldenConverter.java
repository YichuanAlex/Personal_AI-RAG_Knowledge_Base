package com.winning.ihs.agentrt.rag.golden;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public class OmniDocBenchGoldenConverter {
    private static final ObjectMapper mapper = new ObjectMapper();

    public List<GoldenDocument> convert(Path omniDocBenchJson, int limit) throws IOException {
        JsonNode root = mapper.readTree(omniDocBenchJson.toFile());
        if (!root.isArray()) return List.of();
        List<GoldenDocument> docs = new ArrayList<>();
        for (JsonNode page : root) {
            GoldenDocument doc = convertPage(page);
            if (doc != null && GoldenValidator.validate(doc).isValid()) docs.add(doc);
            if (limit > 0 && docs.size() >= limit) break;
        }
        return docs;
    }

    public List<Path> write(Path omniDocBenchJson, Path outputDir, int limit) throws IOException {
        Files.createDirectories(outputDir);
        List<Path> written = new ArrayList<>();
        for (GoldenDocument doc : convert(omniDocBenchJson, limit)) {
            Path path = outputDir.resolve(doc.getDocId() + ".json");
            mapper.writerWithDefaultPrettyPrinter().writeValue(path.toFile(), doc);
            written.add(path);
        }
        return written;
    }

    private GoldenDocument convertPage(JsonNode page) {
        JsonNode pageInfo = page.path("page_info");
        String imagePath = pageInfo.path("image_path").asText("omnidocbench-page");
        String dataSource = pageInfo.path("page_attribute").path("data_source").asText("omnidocbench");
        int pageNo = Math.max(1, pageInfo.path("page_no").asInt(0) + 1);

        PageBuild build = buildPage(page.path("layout_dets"), pageNo);
        if (build.regions.title + build.regions.text + build.regions.table + build.regions.figure + build.regions.formula == 0) {
            return null;
        }

        GoldenDocument doc = new GoldenDocument();
        doc.setDocId(safeDocId(imagePath));
        doc.setSourcePath("omnidocbench:" + imagePath);
        doc.setDocType(dataSource);
        doc.setDifficulty(difficulty(build));
        doc.setLanguage(detectLanguage(build.visibleText.toString()));
        doc.setPageCount(1);
        doc.setAnnotator("opendatalab/OmniDocBench");
        doc.setReviewedBy("opendatalab/OmniDocBench");
        doc.setAnnotatedAt(LocalDate.now().toString());
        doc.setGuidelineVersion("1.0");
        doc.setPages(List.of(build.page));

        GoldenDocument.DocLevel docLevel = new GoldenDocument.DocLevel();
        docLevel.setHasTextLayer(true);
        docLevel.setExpectedOcr(false);
        docLevel.setKnownIssues(List.of("converted_from_omnidocbench", "source_page_no=" + pageNo));
        doc.setDocLevel(docLevel);
        return doc;
    }

    private PageBuild buildPage(JsonNode dets, int pageNo) {
        PageBuild build = new PageBuild(pageNo);
        if (!dets.isArray()) {
            build.finish();
            return build;
        }
        List<JsonNode> blocks = new ArrayList<>();
        dets.forEach(blocks::add);
        blocks.sort(Comparator.comparingInt(n -> n.path("order").asInt(Integer.MAX_VALUE)));
        int tableSeq = 1;
        for (JsonNode block : blocks) {
            if (block.path("ignore").asBoolean(false)) continue;
            String category = block.path("category_type").asText("");
            String label = label(category);
            String text = block.path("text").asText("");
            if ("ignore".equals(label)) continue;
            if ("noise".equals(label)) {
                if (!text.isBlank()) build.mustNotContain(text, "OmniDocBench marks as " + category);
                continue;
            }
            build.addRegion(label);
            build.readingOrder.add(label);
            if (!text.isBlank()) {
                build.visibleText.append(text).append('\n');
                build.mustContain(text);
            }
            if ("table".equals(label)) {
                GoldenDocument.TableAnnotation table = table(block, "t" + tableSeq++);
                if (table != null) build.tables.add(table);
            }
        }
        build.finish();
        return build;
    }

    private GoldenDocument.TableAnnotation table(JsonNode block, String fallbackId) {
        String html = block.path("html").asText("");
        if (html.isBlank()) return null;
        Element tableEl = Jsoup.parseBodyFragment(html).selectFirst("table");
        if (tableEl == null) return null;
        Elements rows = tableEl.select("tr");
        int rowCount = rows.size();
        int colCount = rows.stream().mapToInt(r -> r.select("td,th").size()).max().orElse(0);
        if (rowCount < 1 || colCount < 1) return null;

        GoldenDocument.TableAnnotation table = new GoldenDocument.TableAnnotation();
        table.setTableId("t" + block.path("anno_id").asText(fallbackId));
        table.setRows(rowCount);
        table.setCols(colCount);
        table.setHtml(html);
        table.setKeyCells(keyCells(rows, colCount));
        return table;
    }

    private List<GoldenDocument.KeyCell> keyCells(Elements rows, int maxCols) {
        List<GoldenDocument.KeyCell> cells = new ArrayList<>();
        for (int r = 0; r < rows.size() && cells.size() < 3; r++) {
            Elements cols = rows.get(r).select("td,th");
            for (int c = 0; c < cols.size() && c < maxCols && cells.size() < 3; c++) {
                String value = ScoringUtils.normalizeText(cols.get(c).text());
                if (value.isBlank()) continue;
                GoldenDocument.KeyCell cell = new GoldenDocument.KeyCell();
                cell.setRow(r + 1);
                cell.setCol(c + 1);
                cell.setValue(value);
                cells.add(cell);
            }
        }
        return cells;
    }

    private static String label(String category) {
        return switch (category) {
            case "title" -> "title";
            case "table" -> "table";
            case "figure" -> "figure";
            case "equation_isolated", "equation_caption" -> "formula";
            case "header", "footer", "page_number", "abandon" -> "noise";
            case "text_block", "figure_caption", "figure_footnote", "table_caption", "table_footnote",
                    "page_footnote", "code_txt", "code_txt_caption", "reference" -> "text";
            default -> "ignore";
        };
    }

    private static String safeDocId(String imagePath) {
        String base = imagePath.replaceAll("\\.[^.]+$", "");
        return base.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
    }

    private static String detectLanguage(String text) {
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if ((ch >= 0x4E00 && ch <= 0x9FFF) || (ch >= 0x3400 && ch <= 0x4DBF)) return "zh";
        }
        return "en";
    }

    private static List<String> difficulty(PageBuild build) {
        List<String> out = new ArrayList<>();
        if (build.regions.table > 0) out.add("complex_table");
        if (build.regions.formula > 0) out.add("formula");
        if (build.regions.figure > 0) out.add("mixed_text_image");
        if (out.isEmpty()) out.add("plain_text");
        return out;
    }

    private static class PageBuild {
        final GoldenDocument.PageAnnotation page = new GoldenDocument.PageAnnotation();
        final MutableRegionCounts regions = new MutableRegionCounts();
        final List<String> readingOrder = new ArrayList<>();
        final List<GoldenDocument.TextAnchor> anchors = new ArrayList<>();
        final List<GoldenDocument.TableAnnotation> tables = new ArrayList<>();
        final StringBuilder visibleText = new StringBuilder();
        final int pageNo;
        int containCount;

        PageBuild(int pageNo) { this.pageNo = pageNo; }

        void addRegion(String label) {
            switch (label) {
                case "title" -> regions.title++;
                case "table" -> regions.table++;
                case "figure" -> regions.figure++;
                case "formula" -> regions.formula++;
                default -> regions.text++;
            }
        }

        void mustContain(String value) {
            if (containCount >= 8) return;
            String anchor = anchorValue(value);
            if (anchor.isBlank()) return;
            GoldenDocument.TextAnchor textAnchor = new GoldenDocument.TextAnchor();
            textAnchor.setType("must_contain");
            textAnchor.setValue(anchor);
            textAnchor.setPage(1);
            anchors.add(textAnchor);
            containCount++;
        }

        void mustNotContain(String value, String reason) {
            String anchor = anchorValue(value);
            if (anchor.isBlank()) return;
            GoldenDocument.TextAnchor textAnchor = new GoldenDocument.TextAnchor();
            textAnchor.setType("must_not_contain");
            textAnchor.setValue(anchor);
            textAnchor.setPage(1);
            textAnchor.setReason(reason);
            anchors.add(textAnchor);
        }

        void finish() {
            GoldenDocument.RegionCounts counts = new GoldenDocument.RegionCounts();
            counts.setTitle(regions.title);
            counts.setText(regions.text);
            counts.setTable(regions.table);
            counts.setFigure(regions.figure);
            counts.setFormula(regions.formula);
            page.setPage(1);
            page.setRegions(counts);
            page.setReadingOrder(readingOrder);
            page.setTextAnchors(anchors);
            page.setTables(tables);
            page.setFormulas(List.of());
        }
    }

    private static String anchorValue(String value) {
        String normalized = ScoringUtils.normalizeText(value);
        if (normalized.length() <= 120) return normalized;
        return normalized.substring(0, 120).trim();
    }

    private static class MutableRegionCounts {
        int title;
        int text;
        int table;
        int figure;
        int formula;
    }
}
