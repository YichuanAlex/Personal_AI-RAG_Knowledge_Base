package com.winning.ihs.agentrt.rag.eval;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.rag.spi.DocumentBlock;
import com.winning.ihs.agentrt.rag.spi.ParsedArtifact;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 通用语义断言执行器（T6 泛化）。只消费 Parser 产物 ParsedArtifact，零模型、零检索。
 *
 * <p>8 类断言：TEXT_PRESENT / TEXT_ABSENT / READING_ORDER / TABLE_CELL_RELATION /
 * HEADING_HIERARCHY / BOILERPLATE_ABSENT / FORMULA_PRESENCE / SOURCE_GROUNDING。
 */
public final class SemanticAssertionRunner {

    private static final Set<String> FORMULA_LABELS = Set.of(
            "formula", "equation", "equation_isolated", "equation_inline", "inline_formula", "formula_number");
    private static final Set<DocumentBlock.BlockType> BOILERPLATE = Set.of(
            DocumentBlock.BlockType.HEADER, DocumentBlock.BlockType.FOOTER, DocumentBlock.BlockType.PAGE_NUMBER);

    private SemanticAssertionRunner() {}

    public record AssertionResult(String id, SemanticAssertion.Type type, boolean passed, String message) {}

    public static List<AssertionResult> run(ParsedArtifact artifact, List<SemanticAssertion> assertions) {
        List<AssertionResult> out = new ArrayList<>();
        for (SemanticAssertion a : assertions) {
            out.add(evaluate(artifact, a));
        }
        return out;
    }

    public static AssertionResult evaluate(ParsedArtifact artifact, SemanticAssertion a) {
        try {
            return switch (a.type()) {
                case TEXT_PRESENT -> textPresent(artifact, a);
                case TEXT_ABSENT -> textAbsent(artifact, a);
                case READING_ORDER -> readingOrder(artifact, a);
                case TABLE_CELL_RELATION -> tableCellRelation(artifact, a);
                case HEADING_HIERARCHY -> headingHierarchy(artifact, a);
                case BOILERPLATE_ABSENT -> boilerplateAbsent(artifact, a);
                case FORMULA_PRESENCE -> formulaPresence(artifact, a);
                case SOURCE_GROUNDING -> sourceGrounding(artifact, a);
            };
        } catch (RuntimeException ex) {
            return new AssertionResult(a.id(), a.type(), false,
                    "[EVAL_ERROR] " + a.type() + ": " + ex.getMessage());
        }
    }

    // ---------------- helpers ----------------

    private static List<DocumentBlock> allBlocks(ParsedArtifact art) {
        List<DocumentBlock> blocks = art.blocks() == null ? List.of() : new ArrayList<>(art.blocks());
        blocks.sort(Comparator.comparingInt(DocumentBlock::order));
        return blocks;
    }

    private static List<DocumentBlock> onPage(ParsedArtifact art, int page) {
        return allBlocks(art).stream().filter(b -> b.pageNumber() == page).toList();
    }

    private static List<DocumentBlock> bodyBlocks(ParsedArtifact art) {
        return allBlocks(art).stream().filter(b -> !BOILERPLATE.contains(b.type())).toList();
    }

    private static List<DocumentBlock> scoped(ParsedArtifact art, SemanticAssertion a, boolean bodyOnly) {
        List<DocumentBlock> blocks = bodyOnly ? bodyBlocks(art) : allBlocks(art);
        if (a.page() != null) blocks = blocks.stream().filter(b -> b.pageNumber() == a.page()).toList();
        String bt = a.str("blockType");
        if (bt != null && !bt.isBlank()) {
            DocumentBlock.BlockType want = DocumentBlock.BlockType.valueOf(bt.toUpperCase());
            blocks = blocks.stream().filter(b -> b.type() == want).toList();
        }
        return blocks;
    }

    private static boolean containsText(DocumentBlock b, String needle, boolean ci) {
        String hay = b.text() != null ? b.text() : (b.markdown() != null ? b.markdown() : "");
        if (hay == null) return false;
        return ci ? hay.toLowerCase().contains(needle.toLowerCase()) : hay.contains(needle);
    }

    private static String norm(String s) {
        if (s == null) return "";
        return s.toLowerCase().replaceAll("\\s+", " ").trim();
    }

    // ---------------- 8 类断言 ----------------

    private static AssertionResult textPresent(ParsedArtifact art, SemanticAssertion a) {
        String needle = a.str("text");
        boolean ci = a.bool("caseInsensitive", true);
        List<DocumentBlock> blocks = scoped(art, a, false);
        boolean found = blocks.stream().anyMatch(b -> containsText(b, needle, ci));
        return new AssertionResult(a.id(), a.type(), found,
                found ? "found '" + needle + "'"
                      : "missing '" + needle + "' among " + blocks.size() + " scoped blocks");
    }

    private static AssertionResult textAbsent(ParsedArtifact art, SemanticAssertion a) {
        String needle = a.str("text");
        boolean ci = a.bool("caseInsensitive", true);
        boolean bodyOnly = !"all".equalsIgnoreCase(a.str("scope"));
        List<DocumentBlock> blocks = scoped(art, a, bodyOnly);
        List<DocumentBlock> leaks = blocks.stream().filter(b -> containsText(b, needle, ci)).toList();
        return new AssertionResult(a.id(), a.type(), leaks.isEmpty(),
                leaks.isEmpty() ? "absent as required"
                                : "LEAK: '" + needle + "' found in " + leaks.size() + " block(s)");
    }

    private static AssertionResult readingOrder(ParsedArtifact art, SemanticAssertion a) {
        if (a.page() == null) return new AssertionResult(a.id(), a.type(), false, "READING_ORDER requires 'page'");
        List<String> expected = a.list("sequence");
        String mode = a.str("orderMode") == null ? "subsequence" : a.str("orderMode");
        List<String> actual = onPage(art, a.page()).stream()
                .sorted(Comparator.comparingInt(DocumentBlock::order))
                .map(b -> b.type().name()).toList();
        boolean ok = "exact".equalsIgnoreCase(mode)
                ? actual.equals(expected)
                : isSubsequence(expected, actual);
        return new AssertionResult(a.id(), a.type(), ok,
                ok ? "order ok" : "expected " + mode + " " + expected + " but got " + actual);
    }

    private static AssertionResult tableCellRelation(ParsedArtifact art, SemanticAssertion a) {
        int tableIdx = a.intOr("tableIndex", 0);
        List<DocumentBlock> tables = (a.page() == null ? allBlocks(art) : onPage(art, a.page())).stream()
                .filter(b -> b.type() == DocumentBlock.BlockType.TABLE).toList();
        if (tableIdx >= tables.size()) {
            return new AssertionResult(a.id(), a.type(), false,
                    "table #" + tableIdx + " not found (have " + tables.size() + ")");
        }
        String html = tables.get(tableIdx).html();
        if (html == null || html.isBlank()) {
            return new AssertionResult(a.id(), a.type(), false, "table #" + tableIdx + " has no html");
        }
        List<List<String>> rows = parseTable(html);
        int r = a.intOr("row", -1), c = a.intOr("col", -1);
        if (r < 0 || r >= rows.size()) {
            return new AssertionResult(a.id(), a.type(), false,
                    "row " + r + " out of range (rows=" + rows.size() + ")");
        }
        List<String> row = rows.get(r);
        if (c < 0 || c >= row.size()) {
            return new AssertionResult(a.id(), a.type(), false,
                    "col " + c + " out of range (cols=" + row.size() + ")");
        }
        String cell = norm(row.get(c));
        String want = norm(a.str("value"));
        boolean ok = cell.contains(want);

        // optional second cell + relation
        if (ok && a.params().containsKey("row2")) {
            int r2 = a.intOr("row2", -1), c2 = a.intOr("col2", -1);
            String want2 = norm(a.str("value2"));
            if (r2 < 0 || r2 >= rows.size() || c2 < 0 || c2 >= rows.get(r2).size()) {
                ok = false;
            } else {
                String cell2 = norm(rows.get(r2).get(c2));
                ok = cell2.contains(want2);
                if (ok) {
                    String rel = a.str("relation") == null ? "ANY" : a.str("relation");
                    if ("SAME_ROW".equalsIgnoreCase(rel)) ok = (r == r2);
                    else if ("SAME_COL".equalsIgnoreCase(rel)) ok = (c == c2);
                }
            }
        }
        return new AssertionResult(a.id(), a.type(), ok,
                ok ? "cell(" + r + "," + c + ")=" + row.get(c)
                    : "cell(" + r + "," + c + ")=" + row.get(c) + " != '" + a.str("value") + "'");
    }

    private static AssertionResult headingHierarchy(ParsedArtifact art, SemanticAssertion a) {
        List<DocumentBlock> headings = (a.page() == null ? allBlocks(art) : onPage(art, a.page())).stream()
                .filter(b -> b.type() == DocumentBlock.BlockType.HEADING)
                .sorted(Comparator.comparingInt(DocumentBlock::order))
                .toList();
        List<Integer> levels = headings.stream()
                .map(b -> Integer.parseInt(b.metadata().getOrDefault("headingLevel", "0")))
                .toList();

        boolean ok = true;
        String msg = "ok";

        List<Integer> ordered = a.list("orderedLevels").stream().map(Integer::parseInt).toList();
        if (!ordered.isEmpty() && !isSubsequence(ordered, levels)) {
            ok = false; msg = "orderedLevels " + ordered + " not subsequence of " + levels;
        }
        if (a.params().containsKey("maxLevel")) {
            int maxLevel = a.intOr("maxLevel", 99);
            int actualMax = levels.stream().mapToInt(Integer::intValue).max().orElse(0);
            if (actualMax > maxLevel) { ok = false; msg = "max heading level " + actualMax + " > " + maxLevel; }
        }
        // present: list of "level:text"
        List<String> present = a.list("present");
        for (String p : present) {
            int sep = p.indexOf(':');
            if (sep < 0) continue;
            int lvl = Integer.parseInt(p.substring(0, sep));
            String txt = p.substring(sep + 1);
            boolean hit = headings.stream().anyMatch(h ->
                    Integer.parseInt(h.metadata().getOrDefault("headingLevel", "0")) == lvl
                            && containsText(h, txt, true));
            if (!hit) { ok = false; msg = "heading level " + lvl + " '" + txt + "' not found"; }
        }
        return new AssertionResult(a.id(), a.type(), ok, ok ? "ok" : msg);
    }

    private static AssertionResult boilerplateAbsent(ParsedArtifact art, SemanticAssertion a) {
        List<String> phrases = new ArrayList<>();
        if (a.params().containsKey("boilerplate")) phrases.addAll(a.list("boilerplate"));
        if (a.str("text") != null) phrases.add(a.str("text"));
        boolean bodyOnly = !"all".equalsIgnoreCase(a.str("scope"));
        List<DocumentBlock> blocks = scoped(art, a, bodyOnly);
        List<String> leaks = new ArrayList<>();
        for (DocumentBlock b : blocks) {
            for (String p : phrases) {
                if (containsText(b, p, a.bool("caseInsensitive", true))) {
                    leaks.add(p + " @p" + b.pageNumber());
                }
            }
        }
        return new AssertionResult(a.id(), a.type(), leaks.isEmpty(),
                leaks.isEmpty() ? "boilerplate absent from body"
                                : "boilerplate leaked into body: " + leaks);
    }

    private static AssertionResult formulaPresence(ParsedArtifact art, SemanticAssertion a) {
        int need = a.intOr("countAtLeast", 1);
        List<DocumentBlock> formulas = allBlocks(art).stream().filter(b ->
                b.type() == DocumentBlock.BlockType.EQUATION
                        || (b.metadata() != null && FORMULA_LABELS.contains(b.metadata().getOrDefault("rawLabel", "")))
        ).toList();
        boolean ok = formulas.size() >= need;
        if (ok && a.str("latexContains") != null) {
            String want = norm(a.str("latexContains"));
            ok = formulas.stream().anyMatch(f -> norm(f.text()).contains(want)
                    || norm(f.markdown()).contains(want));
        }
        return new AssertionResult(a.id(), a.type(), ok,
                ok ? "formula count=" + formulas.size() + " >= " + need
                    : "formula count=" + formulas.size() + " < " + need);
    }

    private static AssertionResult sourceGrounding(ParsedArtifact art, SemanticAssertion a) {
        List<DocumentBlock> content = allBlocks(art).stream()
                .filter(b -> b.type() != DocumentBlock.BlockType.UNKNOWN
                        && !BOILERPLATE.contains(b.type())
                        && b.quality() != DocumentBlock.BlockQuality.REJECTED)
                .toList();
        long grounded = content.stream().filter(b -> b.pageNumber() > 0).count();
        double coverage = content.isEmpty() ? 0.0 : (double) grounded / content.size();
        double minCov = a.dblOr("minPageCoverage", 1.0);

        boolean ok = coverage >= minCov;
        String msg = String.format("page coverage %.2f >= %.2f", coverage, minCov);

        if (ok && a.str("groundedText") != null) {
            int wantPage = a.intOr("groundedPage", -1);
            List<DocumentBlock> hits = content.stream()
                    .filter(b -> containsText(b, a.str("groundedText"), true)).toList();
            if (hits.isEmpty()) { ok = false; msg = "groundedText not found"; }
            else if (wantPage > 0 && hits.stream().noneMatch(b -> b.pageNumber() == wantPage)) {
                ok = false; msg = "groundedText not on page " + wantPage;
            }
        }
        return new AssertionResult(a.id(), a.type(), ok, ok ? msg : msg);
    }

    // ---------------- 小工具 ----------------

    private static boolean isSubsequence(List<?> sub, List<?> full) {
        int i = 0;
        for (Object o : full) {
            if (i < sub.size() && sub.get(i).equals(o)) i++;
        }
        return i == sub.size();
    }

    private static List<List<String>> parseTable(String html) {
        List<List<String>> rows = new ArrayList<>();
        Matcher tr = Pattern.compile("<tr[\\s>]", Pattern.CASE_INSENSITIVE).matcher(html);
        int cursor = 0;
        while (tr.find()) {
            int start = tr.end();
            int end = html.toLowerCase().indexOf("</tr>", start);
            if (end < 0) end = html.length();
            String rowHtml = html.substring(start, end);
            List<String> cells = new ArrayList<>();
            Matcher td = Pattern.compile("<t[dh][^>]*>(.*?)</t[dh]>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(rowHtml);
            while (td.find()) {
                cells.add(stripTags(td.group(1)).replaceAll("\\s+", " ").trim());
            }
            if (!cells.isEmpty()) rows.add(cells);
            cursor = end;
        }
        return rows;
    }

    private static String stripTags(String s) {
        return s == null ? "" : Pattern.compile("<[^>]+>").matcher(s).replaceAll("");
    }
}
