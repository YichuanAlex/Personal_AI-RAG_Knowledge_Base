package com.winning.ihs.agentrt.tools.db;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 解析域 MD 中的表标题与单表段落 */
public final class SchemaMdParser {

    private static final Logger log = LoggerFactory.getLogger(SchemaMdParser.class);

    /** ## TABLE_NAME（中文描述）或 ## TABLE_NAME(描述) */
    private static final Pattern TABLE_HEADER = Pattern.compile(
            "^##\\s+([A-Za-z0-9_]+)\\s*[（(]([^）)]+)[）)]\\s*$");

    static final int DOMAIN_TRUNCATE_CHARS = 50_000;

    private SchemaMdParser() {}

    public record TableHeader(String tableName, String description, int lineNumber) {}

    public static List<TableHeader> parseTableHeaders(String content) {
        List<TableHeader> headers = new ArrayList<>();
        if (content == null || content.isBlank()) {
            return headers;
        }
        String[] lines = content.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            Matcher m = TABLE_HEADER.matcher(lines[i].trim());
            if (m.matches()) {
                headers.add(new TableHeader(m.group(1).trim().toUpperCase(Locale.ROOT), m.group(2).trim(), i + 1));
            }
        }
        return headers;
    }

    public static List<TableHeader> parseTableHeaders(Path mdPath) {
        try {
            return parseTableHeaders(Files.readString(mdPath, StandardCharsets.UTF_8));
        } catch (IOException e) {
            log.warn("Failed to read schema MD {}: {}", mdPath, e.getMessage());
            return List.of();
        }
    }

    public static String extractTableSection(Path mdPath, String tableName) {
        if (mdPath == null || tableName == null || tableName.isBlank()) {
            return null;
        }
        try {
            return extractTableSection(Files.readString(mdPath, StandardCharsets.UTF_8), tableName);
        } catch (IOException e) {
            log.warn("Failed to read schema MD {}: {}", mdPath, e.getMessage());
            return null;
        }
    }

    static String extractTableSection(String content, String tableName) {
        if (content == null || content.isBlank() || tableName == null || tableName.isBlank()) {
            return null;
        }
        String target = tableName.trim().toUpperCase(Locale.ROOT);
        String[] lines = content.split("\n", -1);
        int start = -1;
        for (int i = 0; i < lines.length; i++) {
            Matcher m = TABLE_HEADER.matcher(lines[i].trim());
            if (m.matches() && target.equals(m.group(1).trim().toUpperCase(Locale.ROOT))) {
                start = i;
                break;
            }
        }
        if (start < 0) {
            return null;
        }
        int end = lines.length;
        for (int i = start + 1; i < lines.length; i++) {
            if (TABLE_HEADER.matcher(lines[i].trim()).matches()) {
                end = i;
                break;
            }
        }
        StringBuilder sb = new StringBuilder();
        for (int i = start; i < end; i++) {
            if (i > start) {
                sb.append('\n');
            }
            sb.append(lines[i]);
        }
        return sb.toString().trim();
    }

    public static String readDomainContent(Path mdPath, boolean truncate) {
        try {
            String content = Files.readString(mdPath, StandardCharsets.UTF_8);
            if (!truncate || content.length() <= DOMAIN_TRUNCATE_CHARS) {
                return content;
            }
            boolean zh = DbToolSupport.isZh();
            String hint = zh
                    ? "\n\n…内容已截断（超过 " + DOMAIN_TRUNCATE_CHARS + " 字符）。请使用 db_help(table=表名) 查看单表结构。"
                    : "\n\n…truncated (over " + DOMAIN_TRUNCATE_CHARS + " chars). Use db_help(table=...) for a single table.";
            return content.substring(0, DOMAIN_TRUNCATE_CHARS) + hint;
        } catch (IOException e) {
            log.warn("Failed to read domain MD {}: {}", mdPath, e.getMessage());
            return null;
        }
    }
}
