package com.winning.ihs.agentrt.rag.golden;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.winning.ihs.agentrt.rag.golden.GoldenDocument.PageAnnotation;
import com.winning.ihs.agentrt.rag.golden.GoldenDocument.RegionCounts;
import com.winning.ihs.agentrt.rag.golden.GoldenDocument.TextAnchor;
import com.winning.ihs.agentrt.rag.golden.GoldenDocument.TableAnnotation;
import com.winning.ihs.agentrt.rag.golden.GoldenDocument.KeyCell;
import com.winning.ihs.agentrt.rag.golden.GoldenDocument.DocLevel;

public class GoldenValidator {

    private static final Set<String> VALID_REGION_LABELS = Set.of(
            "title", "text", "table", "figure", "formula");
    private static final Set<String> VALID_ANCHOR_TYPES = Set.of(
            "must_contain", "must_not_contain");

    public static ValidationResult validate(GoldenDocument doc) {
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        if (doc == null) {
            errors.add("document must not be null");
            return new ValidationResult(errors, warnings);
        }

        checkRequired(doc, errors);
        checkPages(doc, errors, warnings);
        checkDocLevel(doc, errors);

        return new ValidationResult(errors, warnings);
    }

    static void checkRequired(GoldenDocument doc, List<String> errors) {
        if (isBlank(doc.getDocId()))
            errors.add("docId must not be null or blank");
        if (isBlank(doc.getSourcePath()))
            errors.add("sourcePath must not be null or blank");
        if (isBlank(doc.getDocType()))
            errors.add("docType must not be null or blank");
        if (isBlank(doc.getLanguage()))
            errors.add("language must not be null or blank");
        if (isBlank(doc.getAnnotator()))
            errors.add("annotator must not be null or blank");
        if (isBlank(doc.getReviewedBy()))
            errors.add("reviewedBy must not be null or blank");
        if (isBlank(doc.getAnnotatedAt()))
            errors.add("annotatedAt must not be null or blank");
        if (!"1.0".equals(doc.getGuidelineVersion()))
            errors.add("guidelineVersion must be \"1.0\" but got: " + doc.getGuidelineVersion());
        if (doc.getPages() == null)
            errors.add("pages must not be null");
        if (doc.getDocLevel() == null)
            errors.add("docLevel must not be null");
        if (doc.getDifficulty() == null || doc.getDifficulty().isEmpty())
            errors.add("difficulty must not be null or empty");
    }

    static void checkPages(GoldenDocument doc, List<String> errors, List<String> warnings) {
        if (doc.getPages() == null) return;

        for (int i = 0; i < doc.getPages().size(); i++) {
            PageAnnotation p = doc.getPages().get(i);
            if (p == null) {
                errors.add("pages[" + i + "] must not be null");
                continue;
            }
            if (p.getPage() < 1)
                errors.add("pages[" + i + "].page must be >= 1, got: " + p.getPage());

            checkRegions(p, i, errors);
            checkReadingOrder(p, i, errors, warnings);
            checkTextAnchors(p, i, errors);
            checkTables(p, i, errors);
        }
    }

    static void checkRegions(PageAnnotation p, int pageIdx, List<String> errors) {
        RegionCounts r = p.getRegions();
        if (r == null) {
            errors.add("pages[" + pageIdx + "].regions must not be null");
            return;
        }
        if (r.getTitle() < 0)
            errors.add("pages[" + pageIdx + "].regions.title must be >= 0");
        if (r.getText() < 0)
            errors.add("pages[" + pageIdx + "].regions.text must be >= 0");
        if (r.getTable() < 0)
            errors.add("pages[" + pageIdx + "].regions.table must be >= 0");
        if (r.getFigure() < 0)
            errors.add("pages[" + pageIdx + "].regions.figure must be >= 0");
        if (r.getFormula() < 0)
            errors.add("pages[" + pageIdx + "].regions.formula must be >= 0");
    }

    static void checkReadingOrder(PageAnnotation p, int pageIdx, List<String> errors, List<String> warnings) {
        List<String> order = p.getReadingOrder();
        if (order == null) {
            errors.add("pages[" + pageIdx + "].readingOrder must not be null");
            return;
        }
        for (int j = 0; j < order.size(); j++) {
            String label = order.get(j);
            if (!VALID_REGION_LABELS.contains(label))
                warnings.add("pages[" + pageIdx + "].readingOrder[" + j + "] unknown label: " + label);
        }
    }

    static void checkTextAnchors(PageAnnotation p, int pageIdx, List<String> errors) {
        List<TextAnchor> anchors = p.getTextAnchors();
        if (anchors == null) {
            p.setTextAnchors(List.of());
            return;
        }
        for (int j = 0; j < anchors.size(); j++) {
            TextAnchor a = anchors.get(j);
            if (a == null) {
                errors.add("pages[" + pageIdx + "].textAnchors[" + j + "] must not be null");
                continue;
            }
            if (!VALID_ANCHOR_TYPES.contains(a.getType()))
                errors.add("pages[" + pageIdx + "].textAnchors[" + j + "].type must be must_contain or must_not_contain, got: " + a.getType());
            if (isBlank(a.getValue()))
                errors.add("pages[" + pageIdx + "].textAnchors[" + j + "].value must not be null or blank");
            if ("must_not_contain".equals(a.getType()) && isBlank(a.getReason()))
                errors.add("pages[" + pageIdx + "].textAnchors[" + j + "].reason is required for must_not_contain");
        }
    }

    static void checkTables(PageAnnotation p, int pageIdx, List<String> errors) {
        List<TableAnnotation> tables = p.getTables();
        if (tables == null) {
            p.setTables(List.of());
            return;
        }
        Set<String> seenTableIds = new HashSet<>();
        for (int j = 0; j < tables.size(); j++) {
            TableAnnotation t = tables.get(j);
            if (t == null) {
                errors.add("pages[" + pageIdx + "].tables[" + j + "] must not be null");
                continue;
            }
            String tid = t.getTableId();
            if (isBlank(tid))
                errors.add("pages[" + pageIdx + "].tables[" + j + "].tableId must not be null or blank");
            else if (!seenTableIds.add(tid))
                errors.add("duplicate tableId on same page: " + tid);
            if (t.getRows() < 1)
                errors.add("pages[" + pageIdx + "].tables[" + j + "].rows must be >= 1, got: " + t.getRows());
            if (t.getCols() < 1)
                errors.add("pages[" + pageIdx + "].tables[" + j + "].cols must be >= 1, got: " + t.getCols());
            checkKeyCells(t, pageIdx, j, errors);
        }
    }

    static void checkKeyCells(TableAnnotation t, int pageIdx, int tableIdx, List<String> errors) {
        List<KeyCell> cells = t.getKeyCells();
        if (cells == null) {
            t.setKeyCells(List.of());
            return;
        }
        for (int k = 0; k < cells.size(); k++) {
            KeyCell c = cells.get(k);
            if (c == null) {
                errors.add("pages[" + pageIdx + "].tables[" + tableIdx + "].keyCells[" + k + "] must not be null");
                continue;
            }
            if (c.getRow() < 1 || c.getRow() > t.getRows())
                errors.add("pages[" + pageIdx + "].tables[" + tableIdx + "].keyCells[" + k + "].row " + c.getRow()
                        + " out of range [1," + t.getRows() + "]");
            if (c.getCol() < 1 || c.getCol() > t.getCols())
                errors.add("pages[" + pageIdx + "].tables[" + tableIdx + "].keyCells[" + k + "].col " + c.getCol()
                        + " out of range [1," + t.getCols() + "]");
            if (isBlank(c.getValue()))
                errors.add("pages[" + pageIdx + "].tables[" + tableIdx + "].keyCells[" + k + "].value must not be null or blank");
        }
    }

    static void checkDocLevel(GoldenDocument doc, List<String> errors) {
        DocLevel dl = doc.getDocLevel();
        if (dl == null) return;
        if (dl.getKnownIssues() == null)
            errors.add("docLevel.knownIssues must not be null (use empty list)");
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    public record ValidationResult(List<String> errors, List<String> warnings) {
        public boolean isValid() { return errors.isEmpty(); }
        public boolean hasWarnings() { return !warnings.isEmpty(); }
    }
}
