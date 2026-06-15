package com.winning.ihs.agentrt.mcp.tdx;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import java.util.regex.Pattern;

/**
 * TQLEX 内部接口参数构建 — 对应 Python api_data.py。
 * 18 种 mode 的参数列表构建 + 自动推断 mode。
 */
public class ApiDataResolver {

    private static final ObjectMapper OM = new ObjectMapper();
    private static final Pattern NON_DIGIT = Pattern.compile("[^\\d]");

    // ===== 入口 =====

    public static Resolved resolve(Map<String, Object> fields) {
        String entry = requireStr("entry", fields.get("entry"));
        String mode = optStr(fields.get("mode"));
        if (mode == null || mode.isBlank()) mode = inferMode(fields);
        List<Object> params = buildParams(mode, fields);
        return new Resolved(entry, mode, params);
    }

    public record Resolved(String entry, String mode, List<Object> params) {}

    // ===== 日期规范化 =====

    static String normalizeDate(Object value) {
        if (value == null) return "";
        String text = value.toString().trim();
        String compact = NON_DIGIT.matcher(text).replaceAll("");
        if (compact.length() == 8 && compact.chars().allMatch(Character::isDigit)) return compact;
        return text.isEmpty() ? "" : text;
    }

    static String asNonnegInt(Object value, String defaultVal) {
        if (value instanceof Boolean) return defaultVal;
        if (value instanceof Integer i && i >= 0) return String.valueOf(i);
        if (value instanceof String s && s.trim().chars().allMatch(Character::isDigit) && !s.trim().isEmpty()) return s.trim();
        return defaultVal;
    }

    static String optStr(Object value) {
        return optStr(value, "");
    }

    static String optStr(Object value, String defaultVal) {
        if (value == null) return defaultVal;
        String s = value.toString().trim();
        return s.isEmpty() ? defaultVal : s;
    }

    static String requireStr(String name, Object value) {
        String s = optStr(value, "");
        if (s.isEmpty()) throw new IllegalArgumentException("缺少必填参数：" + name);
        return s;
    }

    // ===== 18 种 mode =====

    static List<Object> buildParams(String mode, Map<String, Object> fields) {
        switch (mode) {
            case "raw": {
                Object params = fields.get("params");
                if (params instanceof String s) {
                    try { params = OM.readValue(s, List.class); } catch (Exception e) {
                        throw new IllegalArgumentException("mode=raw 需要 params 为 JSON 数组: " + e.getMessage());
                    }
                }
                if (!(params instanceof List)) throw new IllegalArgumentException("mode=raw 需要 params 为 JSON 数组");
                return new ArrayList<>((List<?>) params);
            }
            case "code-only":
                return List.of(requireStr("code", fields.get("code")));
            case "code-fixed-tag":
                return List.of(requireStr("code", fields.get("code")), requireStr("fixedTag", fields.get("fixedTag")));
            case "fixed-tag-code":
                return List.of(requireStr("fixedTag", fields.get("fixedTag")), requireStr("code", fields.get("code")));
            case "code-fixed-tag-extra":
                return List.of(requireStr("code", fields.get("code")), requireStr("fixedTag", fields.get("fixedTag")), optStr(fields.get("extra")));
            case "code-fixed-tag-date-three-extras":
                return List.of(requireStr("code", fields.get("code")), requireStr("fixedTag", fields.get("fixedTag")),
                        normalizeDate(fields.get("date")), optStr(fields.get("extraOne"), "0"),
                        optStr(fields.get("extraTwo"), "0"), optStr(fields.get("extraThree"), "0"));
            case "code-extra":
                return List.of(requireStr("code", fields.get("code")), optStr(fields.get("extra")));
            case "code-two-extras":
                return List.of(requireStr("code", fields.get("code")), optStr(fields.get("extraOne")), optStr(fields.get("extraTwo")));
            case "fixed-tag-code-extra":
                return List.of(requireStr("fixedTag", fields.get("fixedTag")), requireStr("code", fields.get("code")), optStr(fields.get("extra")));
            case "fixed-tag-code-two-extras":
                return List.of(requireStr("fixedTag", fields.get("fixedTag")), optStr(fields.get("code")),
                        optStr(fields.get("extraOne")), optStr(fields.get("extraTwo")));
            case "fixed-tag-code-three-extras":
                return List.of(requireStr("fixedTag", fields.get("fixedTag")), optStr(fields.get("code")),
                        optStr(fields.get("extraOne")), optStr(fields.get("extraTwo")), optStr(fields.get("extraThree")));
            case "branch-code-time":
                return List.of(requireStr("branch", fields.get("branch")), requireStr("code", fields.get("code")), optStr(fields.get("timeType")));
            case "query-type-target-stock":
                return List.of(requireStr("queryType", fields.get("queryType")), requireStr("targetCode", fields.get("targetCode")), optStr(fields.get("stockCode")));
            case "industry-title":
                return List.of(requireStr("industryCode", fields.get("industryCode")), optStr(fields.get("title")));
            case "industry-code":
                return List.of(requireStr("industryCode", fields.get("industryCode")));
            case "code-date-range-page":
                return List.of(requireStr("code", fields.get("code")), optStr(fields.get("fixedTag")),
                        normalizeDate(fields.get("beginDate")), normalizeDate(fields.get("endDate")),
                        asNonnegInt(fields.get("clickIndex"), "1"), asNonnegInt(fields.get("pageNo"), "1"),
                        asNonnegInt(fields.get("pageSize"), "20"));
            case "code-fixed-tag-report-cursor-page":
                return List.of(requireStr("code", fields.get("code")), requireStr("fixedTag", fields.get("fixedTag")),
                        "", normalizeDate(fields.get("reportDate")),
                        asNonnegInt(fields.get("cursor"), "1"), asNonnegInt(fields.get("pageNo"), "1"),
                        asNonnegInt(fields.get("pageSize"), "20"));
            case "code-sort-report-type-click-page":
                return List.of(requireStr("code", fields.get("code")), optStr(fields.get("sortType")),
                        requireStr("reportDate", normalizeDate(fields.get("reportDate"))),
                        optStr(fields.get("typeValue"), "99"),
                        asNonnegInt(fields.get("clickIndex"), "1"), asNonnegInt(fields.get("pageNo"), "1"),
                        asNonnegInt(fields.get("pageSize"), "20"));
            case "query-key-code-flag":
                return List.of(requireStr("queryKey", fields.get("queryKey")), requireStr("code", fields.get("code")), optStr(fields.get("compareFlag")));
            case "query-key-code-extra":
                return List.of(requireStr("queryKey", fields.get("queryKey")), requireStr("code", fields.get("code")), optStr(fields.get("extra")));
            default:
                throw new IllegalArgumentException("不支持的 mode: " + mode);
        }
    }

    // ===== 自动推断 =====

    static String inferMode(Map<String, Object> fields) {
        if (fields.get("params") != null) return "raw";
        if (fields.get("branch") != null) return "branch-code-time";
        if (fields.get("queryType") != null && fields.get("targetCode") != null) return "query-type-target-stock";
        if (fields.get("queryKey") != null) {
            return (fields.get("compareFlag") != null) ? "query-key-code-flag" : "query-key-code-extra";
        }
        if (fields.get("industryCode") != null) {
            return (fields.get("title") != null) ? "industry-title" : "industry-code";
        }
        if (fields.get("beginDate") != null || fields.get("endDate") != null) return "code-date-range-page";
        if (fields.get("reportDate") != null && fields.get("sortType") != null) return "code-sort-report-type-click-page";
        if (fields.get("reportDate") != null && fields.get("fixedTag") != null) return "code-fixed-tag-report-cursor-page";
        if (fields.get("fixedTag") != null && fields.get("code") != null) {
            String entry = optStr(fields.get("entry"));
            if (entry.endsWith("_gsgk") || entry.contains(".tdxf10_gg_gsgk")) return "fixed-tag-code";
            return "code-fixed-tag";
        }
        if (fields.get("code") != null) return "code-only";
        throw new IllegalArgumentException("无法自动推断 mode，请显式传 mode 或 params");
    }
}