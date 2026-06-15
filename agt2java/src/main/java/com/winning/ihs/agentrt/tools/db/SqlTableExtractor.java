package com.winning.ihs.agentrt.tools.db;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 从 SQL 中提取表名，用于跨数据源软提示 */
final class SqlTableExtractor {

    private static final Pattern FROM_JOIN = Pattern.compile(
            "(?i)\\b(?:FROM|JOIN)\\s+([A-Za-z0-9_$.\"]+)");

    private SqlTableExtractor() {}

    static List<String> extractTableNames(String sql) {
        if (sql == null || sql.isBlank()) {
            return List.of();
        }
        Set<String> names = new LinkedHashSet<>();
        Matcher m = FROM_JOIN.matcher(sql);
        while (m.find()) {
            String raw = m.group(1).replace("\"", "").trim();
            if (raw.isEmpty() || "dual".equalsIgnoreCase(raw)) {
                continue;
            }
            int dot = raw.lastIndexOf('.');
            if (dot >= 0 && dot < raw.length() - 1) {
                raw = raw.substring(dot + 1);
            }
            names.add(raw.toUpperCase(Locale.ROOT));
        }
        return new ArrayList<>(names);
    }
}
