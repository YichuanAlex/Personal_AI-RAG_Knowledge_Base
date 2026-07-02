package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.spi.ParsedDocument;
import com.winning.ihs.agentrt.rag.spi.RagDocumentReader;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.text.SimpleDateFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * XLSX reader using Apache POI — preserves sheet names, row/column structure as Markdown table.
 *
 * <p>Registered for MIME: application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.
 * Critical for medical scenarios: lab reports, drug lists, test results.</p>
 */
public class PoiXlsxReader implements RagDocumentReader {

    private static final Logger log = LoggerFactory.getLogger(PoiXlsxReader.class);

    @Override
    public List<String> supportedMimeTypes() {
        return List.of("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    }

    @Override
    public ParsedDocument read(byte[] rawBytes, String title, String uri) {
        if (rawBytes == null || rawBytes.length == 0) {
            log.warn("PoiXlsxReader: empty input for '{}'", title);
            return null;
        }
        String docTitle = title != null ? title : "untitled";

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(rawBytes))) {
            StringBuilder sb = new StringBuilder();

            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                Sheet sheet = wb.getSheetAt(i);
                String sheetName = sheet.getSheetName();
                sb.append("\n## ").append(sheetName).append("\n\n");

                int lastRow = sheet.getLastRowNum();
                if (lastRow < 0) {
                    sb.append("_(empty sheet)_\n\n");
                    continue;
                }

                int maxCols = detectMaxCols(sheet, lastRow);
                if (maxCols == 0) {
                    sb.append("_(no data)_\n\n");
                    continue;
                }

                int firstDataRow = findFirstDataRow(sheet, lastRow, maxCols);

                for (int r = 0; r <= lastRow; r++) {
                    Row row = sheet.getRow(r);
                    if (row == null || isRowEmpty(row, maxCols)) continue;

                    sb.append("| ");
                    for (int c = 0; c < maxCols; c++) {
                        sb.append(getCellText(row, c)).append(" | ");
                    }
                    sb.append("\n");

                    if (r == firstDataRow) {
                        sb.append("| ");
                        for (int c = 0; c < maxCols; c++) sb.append("--- | ");
                        sb.append("\n");
                    }
                }
                sb.append("\n");
            }

            String text = sb.toString().trim();
            if (text.isEmpty()) {
                log.warn("PoiXlsxReader: extracted empty text from '{}'", docTitle);
                return null;
            }

            Map<String, String> meta = new LinkedHashMap<>();
            meta.put("format", "xlsx");
            meta.put("sheetCount", String.valueOf(wb.getNumberOfSheets()));
            meta.put("extractionMethod", "native");

            log.info("PoiXlsxReader: extracted {} chars from '{}' ({} sheets)", text.length(), docTitle, wb.getNumberOfSheets());
            return new ParsedDocument(docTitle, text, meta, uri);

        } catch (Exception e) {
            log.warn("PoiXlsxReader: parse failed for '{}': {}", docTitle, e.getMessage());
            return null;
        }
    }

    private int detectMaxCols(Sheet sheet, int lastRow) {
        int max = 0;
        int checkRows = Math.min(lastRow + 1, 20);
        for (int r = 0; r < checkRows; r++) {
            Row row = sheet.getRow(r);
            if (row != null && row.getLastCellNum() > max) {
                max = row.getLastCellNum();
            }
        }
        return max;
    }

    private int findFirstDataRow(Sheet sheet, int lastRow, int maxCols) {
        for (int r = 0; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row != null && !isRowEmpty(row, maxCols)) return r;
        }
        return 0;
    }

    private boolean isRowEmpty(Row row, int maxCols) {
        for (int c = 0; c < maxCols; c++) {
            Cell cell = row.getCell(c);
            if (cell != null) {
                String text = getCellString(cell);
                if (text != null && !text.isBlank()) return false;
            }
        }
        return true;
    }

    private String getCellText(Row row, int col) {
        Cell cell = row.getCell(col);
        if (cell == null) return "";
        return getCellString(cell).replace("|", "\\|");
    }

    private String getCellString(Cell cell) {
        switch (cell.getCellType()) {
            case STRING:
                return cell.getStringCellValue().trim();
            case NUMERIC:
                if (DateUtil.isCellDateFormatted(cell)) {
                    return new SimpleDateFormat("yyyy-MM-dd").format(cell.getDateCellValue());
                }
                double val = cell.getNumericCellValue();
                if (val == Math.floor(val) && !Double.isInfinite(val)) {
                    return String.valueOf((long) val);
                }
                return String.valueOf(val);
            case BOOLEAN:
                return String.valueOf(cell.getBooleanCellValue());
            case FORMULA:
                try {
                    return cell.getStringCellValue().trim();
                } catch (Exception e) {
                    try {
                        double fv = cell.getNumericCellValue();
                        return fv == Math.floor(fv) ? String.valueOf((long) fv) : String.valueOf(fv);
                    } catch (Exception e2) {
                        return "";
                    }
                }
            default:
                return "";
        }
    }
}
