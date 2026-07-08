package com.winning.ihs.agentrt.rag.golden;

import java.util.List;

public class GoldenDocument {
    private String docId;
    private String sourcePath;
    private String docType;
    private List<String> difficulty;
    private String language;
    private int pageCount;
    private String annotator;
    private String reviewedBy;
    private String annotatedAt;
    private String guidelineVersion;
    private List<PageAnnotation> pages;
    private DocLevel docLevel;

    public String getDocId() { return docId; }
    public void setDocId(String docId) { this.docId = docId; }
    public String getSourcePath() { return sourcePath; }
    public void setSourcePath(String sourcePath) { this.sourcePath = sourcePath; }
    public String getDocType() { return docType; }
    public void setDocType(String docType) { this.docType = docType; }
    public List<String> getDifficulty() { return difficulty; }
    public void setDifficulty(List<String> difficulty) { this.difficulty = difficulty; }
    public String getLanguage() { return language; }
    public void setLanguage(String language) { this.language = language; }
    public int getPageCount() { return pageCount; }
    public void setPageCount(int pageCount) { this.pageCount = pageCount; }
    public String getAnnotator() { return annotator; }
    public void setAnnotator(String annotator) { this.annotator = annotator; }
    public String getReviewedBy() { return reviewedBy; }
    public void setReviewedBy(String reviewedBy) { this.reviewedBy = reviewedBy; }
    public String getAnnotatedAt() { return annotatedAt; }
    public void setAnnotatedAt(String annotatedAt) { this.annotatedAt = annotatedAt; }
    public String getGuidelineVersion() { return guidelineVersion; }
    public void setGuidelineVersion(String guidelineVersion) { this.guidelineVersion = guidelineVersion; }
    public List<PageAnnotation> getPages() { return pages; }
    public void setPages(List<PageAnnotation> pages) { this.pages = pages; }
    public DocLevel getDocLevel() { return docLevel; }
    public void setDocLevel(DocLevel docLevel) { this.docLevel = docLevel; }

    public static class PageAnnotation {
        private int page;
        private RegionCounts regions;
        private List<String> readingOrder;
        private List<TextAnchor> textAnchors;
        private List<TableAnnotation> tables;
        private List<FormulaAnnotation> formulas;

        public int getPage() { return page; }
        public void setPage(int page) { this.page = page; }
        public RegionCounts getRegions() { return regions; }
        public void setRegions(RegionCounts regions) { this.regions = regions; }
        public List<String> getReadingOrder() { return readingOrder; }
        public void setReadingOrder(List<String> readingOrder) { this.readingOrder = readingOrder; }
        public List<TextAnchor> getTextAnchors() { return textAnchors; }
        public void setTextAnchors(List<TextAnchor> textAnchors) { this.textAnchors = textAnchors; }
        public List<TableAnnotation> getTables() { return tables; }
        public void setTables(List<TableAnnotation> tables) { this.tables = tables; }
        public List<FormulaAnnotation> getFormulas() { return formulas; }
        public void setFormulas(List<FormulaAnnotation> formulas) { this.formulas = formulas; }
    }

    public static class RegionCounts {
        private int title;
        private int text;
        private int table;
        private int figure;
        private int formula;

        public int getTitle() { return title; }
        public void setTitle(int title) { this.title = title; }
        public int getText() { return text; }
        public void setText(int text) { this.text = text; }
        public int getTable() { return table; }
        public void setTable(int table) { this.table = table; }
        public int getFigure() { return figure; }
        public void setFigure(int figure) { this.figure = figure; }
        public int getFormula() { return formula; }
        public void setFormula(int formula) { this.formula = formula; }
    }

    public static class TextAnchor {
        private String type;
        private String value;
        private int page;
        private String reason;

        public String getType() { return type; }
        public void setType(String type) { this.type = type; }
        public String getValue() { return value; }
        public void setValue(String value) { this.value = value; }
        public int getPage() { return page; }
        public void setPage(int page) { this.page = page; }
        public String getReason() { return reason; }
        public void setReason(String reason) { this.reason = reason; }
    }

    public static class TableAnnotation {
        private String tableId;
        private int rows;
        private int cols;
        private String html;
        private List<KeyCell> keyCells;

        public String getTableId() { return tableId; }
        public void setTableId(String tableId) { this.tableId = tableId; }
        public int getRows() { return rows; }
        public void setRows(int rows) { this.rows = rows; }
        public int getCols() { return cols; }
        public void setCols(int cols) { this.cols = cols; }
        public String getHtml() { return html; }
        public void setHtml(String html) { this.html = html; }
        public List<KeyCell> getKeyCells() { return keyCells; }
        public void setKeyCells(List<KeyCell> keyCells) { this.keyCells = keyCells; }
    }

    public static class KeyCell {
        private int row;
        private int col;
        private String value;

        public int getRow() { return row; }
        public void setRow(int row) { this.row = row; }
        public int getCol() { return col; }
        public void setCol(int col) { this.col = col; }
        public String getValue() { return value; }
        public void setValue(String value) { this.value = value; }
    }

    public static class FormulaAnnotation {}

    public static class DocLevel {
        private boolean hasTextLayer;
        private boolean expectedOcr;
        private List<String> knownIssues;

        public boolean isHasTextLayer() { return hasTextLayer; }
        public void setHasTextLayer(boolean hasTextLayer) { this.hasTextLayer = hasTextLayer; }
        public boolean isExpectedOcr() { return expectedOcr; }
        public void setExpectedOcr(boolean expectedOcr) { this.expectedOcr = expectedOcr; }
        public List<String> getKnownIssues() { return knownIssues; }
        public void setKnownIssues(List<String> knownIssues) { this.knownIssues = knownIssues; }
    }
}