package com.winning.ihs.agentic.modules.auth.pmis;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 解析 PMIS LBREST query 返回的 records + metaData。 */
public final class PmisRecordParser {

    private PmisRecordParser() {}

    public static List<Map<String, String>> parseRows(JsonNode queryResult) {
        JsonNode records = queryResult.path("records");
        if (!records.isArray() || records.isEmpty()) {
            return List.of();
        }

        List<String> columns = readColumns(queryResult);
        List<Map<String, String>> rows = new ArrayList<>();
        for (JsonNode record : records) {
            JsonNode valuesNode = record.isArray() ? record : record.path("values");
            if (!valuesNode.isArray()) {
                continue;
            }
            Map<String, String> row = new LinkedHashMap<>();
            for (int i = 0; i < valuesNode.size(); i++) {
                String colName = i < columns.size() ? columns.get(i) : ("col_" + i);
                row.put(colName, extractText(valuesNode.get(i)));
            }
            rows.add(row);
        }
        return rows;
    }

    public static Map<String, String> firstRow(JsonNode queryResult) {
        List<Map<String, String>> rows = parseRows(queryResult);
        return rows.isEmpty() ? Map.of() : rows.get(0);
    }

    private static List<String> readColumns(JsonNode queryResult) {
        JsonNode colInfo = queryResult.path("metaData").path("colInfo");
        if (!colInfo.isArray()) {
            return List.of();
        }
        List<String> columns = new ArrayList<>();
        for (JsonNode col : colInfo) {
            String label = col.path("label").asText("");
            if (label.isBlank()) {
                label = col.path("name").asText("");
            }
            columns.add(label.toLowerCase());
        }
        return columns;
    }

    private static String extractText(JsonNode value) {
        if (value == null || value.isNull() || value.isMissingNode()) {
            return "";
        }
        if (value.isObject() && value.has("$value")) {
            JsonNode inner = value.get("$value");
            return inner == null || inner.isNull() ? "" : inner.asText("");
        }
        return value.asText("");
    }
}
