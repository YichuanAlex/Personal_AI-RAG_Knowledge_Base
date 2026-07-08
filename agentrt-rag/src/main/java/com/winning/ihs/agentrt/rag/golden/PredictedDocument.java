package com.winning.ihs.agentrt.rag.golden;

import java.util.List;

public record PredictedDocument(
    String docId,
    boolean parseSuccess,
    String errorMessage,
    List<PredictedPage> pages
) {
    public record PredictedPage(
        int page,
        int detectedTitle,
        int detectedText,
        int detectedTable,
        int detectedFigure,
        int detectedFormula,
        List<String> readingOrderLabels,
        String extractedText,
        int garbledBlockCount,
        boolean hasPageNumberMetadata,
        List<PredictedTable> tables,
        int droppedRegionCount
    ) {
        public PredictedPage(int page, int detectedTitle, int detectedText, int detectedTable,
                             int detectedFigure, int detectedFormula, List<String> readingOrderLabels,
                             String extractedText, int garbledBlockCount, boolean hasPageNumberMetadata) {
            this(page, detectedTitle, detectedText, detectedTable, detectedFigure, detectedFormula,
                    readingOrderLabels, extractedText, garbledBlockCount, hasPageNumberMetadata, List.of(), 0);
        }

        public PredictedPage(int page, int detectedTitle, int detectedText, int detectedTable,
                             int detectedFigure, int detectedFormula, List<String> readingOrderLabels,
                             String extractedText, int garbledBlockCount, boolean hasPageNumberMetadata,
                             List<PredictedTable> tables) {
            this(page, detectedTitle, detectedText, detectedTable, detectedFigure, detectedFormula,
                    readingOrderLabels, extractedText, garbledBlockCount, hasPageNumberMetadata, tables, 0);
        }

        public int totalBlocks() {
            return detectedTitle + detectedText + detectedTable + detectedFigure + detectedFormula;
        }
    }

    public record PredictedTable(String tableId, String html) {}
}
