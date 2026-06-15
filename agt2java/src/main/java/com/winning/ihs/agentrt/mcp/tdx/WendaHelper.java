package com.winning.ihs.agentrt.mcp.tdx;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 问达 URL 构建 + 查询拼接 — 对应 Python wenda.py。
 */
public class WendaHelper {

    static String normalizeDate(String value) {
        if (value == null || value.isBlank()) return "";
        String text = value.trim();
        return (text.length() == 8 && text.chars().allMatch(Character::isDigit)) ? text : "";
    }

    static String pick(Map<String, Object> fields, String... keys) {
        for (String key : keys) {
            Object value = fields.get(key);
            if (value instanceof String s && !s.isBlank()) return s.trim();
        }
        return null;
    }

    /**
     * 构建问达查询字符串 — 对应 Python build_wenda_query。
     */
    static String buildWendaQuery(Map<String, Object> fields) {
        // extra_json 已在 TdxFinanceTool 中合并到 fields
        String[] structuredKeys = {"name", "symbol", "bdate", "edate", "keywords", "desc", "raw"};
        boolean hasStructured = false;
        for (String k : structuredKeys) {
            if (pick(fields, k) != null) { hasStructured = true; break; }
        }
        if (hasStructured) {
            String name = orEmpty(pick(fields, "name", "symbol", "query"));
            String bdate = normalizeDate(orEmpty(pick(fields, "bdate")));
            String edate = normalizeDate(orEmpty(pick(fields, "edate")));
            String keywords = orEmpty(pick(fields, "keywords"));
            String raw = orEmpty(pick(fields, "raw", "desc"));
            return name + "|" + bdate + "|" + edate + "|" + keywords + "|" + raw;
        }
        String query = pick(fields, "query");
        return (query != null) ? query : "";
    }

    /**
     * 判断是否需要 Tdx-Auth — 对应 Python requires_tdx_auth。
     */
    static boolean requiresTdxAuth(String apiUrl) {
        return apiUrl != null && apiUrl.startsWith("https://www.tdx.com.cn/wenda/api/tools/");
    }

    /**
     * 构建问达 URL — 对应 Python build_wenda_url。
     */
    static String buildWendaUrl(String apiUrl, String query) {
        if (requiresTdxAuth(apiUrl)) {
            return apiUrl + "?query=" + URLEncoder.encode(query, StandardCharsets.UTF_8);
        }
        // 非 tdx.com.cn 的 URL，拆分 query 为结构化参数
        String[] parts = query.split("\\|", 5);
        String target = (parts.length > 0) ? parts[0].replace(":", "") : "";
        String bdate = normalizeDate((parts.length > 1) ? parts[1] : "");
        String edate = normalizeDate((parts.length > 2) ? parts[2] : "");
        String keywords = ((parts.length > 3) ? parts[3] : "").replace("、", " ").replace("，", " ").trim();
        String raw = (parts.length > 4) ? parts[4].trim() : null;

        String queryParam = target + ":" + bdate + "-" + edate + ":" + keywords;
        StringBuilder url = new StringBuilder(apiUrl);
        url.append("?query=").append(URLEncoder.encode(queryParam, StandardCharsets.UTF_8));
        if (raw != null && !raw.isEmpty()) {
            url.append("&raw=").append(URLEncoder.encode(raw, StandardCharsets.UTF_8));
        }
        return url.toString();
    }

    private static String orEmpty(String s) { return (s != null) ? s : ""; }
}