package com.winning.ihs.agentrt.mcp.tfs;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

public final class TfsWorkItemHelper {

    private static final Pattern DANGEROUS = Pattern.compile(
            "\\b(SELECT|UNION|JOIN|INSERT|UPDATE|DELETE|DROP|EXEC|EXECUTE|xp_|sp_)\\b", Pattern.CASE_INSENSITIVE);

    private TfsWorkItemHelper() {
    }

    public static String escapeWiql(String str) {
        if (str == null) {
            return "";
        }
        return str.replace("'", "''");
    }

    public static void validateWiqlWhere(String where) {
        if (where == null || where.isBlank()) {
            return;
        }
        if (DANGEROUS.matcher(where).find()) {
            throw new IllegalArgumentException("WIQL WHERE 条件包含禁止的关键字");
        }
        if (Pattern.compile("\\bIN\\s*\\(\\s*SELECT\\b", Pattern.CASE_INSENSITIVE).matcher(where).find()) {
            throw new IllegalArgumentException("禁止子查询");
        }
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> formatWorkItem(Map<String, Object> workItem) {
        Map<String, Object> fields = workItem.get("fields") instanceof Map<?, ?> m
                ? (Map<String, Object>) m : Map.of();
        LinkedHashMap<String, Object> out = new LinkedHashMap<>();
        out.put("id", workItem.get("id"));
        out.put("title", fields.getOrDefault("System.Title", ""));
        out.put("type", fields.getOrDefault("System.WorkItemType", ""));
        out.put("state", fields.getOrDefault("System.State", ""));
        out.put("reason", fields.getOrDefault("System.Reason", ""));
        out.put("priority", fields.getOrDefault("Microsoft.VSTS.Common.Priority", ""));
        out.put("severity", fields.getOrDefault("Microsoft.VSTS.Common.Severity", ""));
        out.put("assignedTo", formatIdentity(fields.get("System.AssignedTo")));
        out.put("createdDate", fields.getOrDefault("System.CreatedDate", ""));
        out.put("changedDate", fields.getOrDefault("System.ChangedDate", ""));
        out.put("project", fields.getOrDefault("System.TeamProject", ""));
        out.put("areaPath", fields.getOrDefault("System.AreaPath", ""));
        out.put("description", fields.getOrDefault("System.Description", ""));
        out.put("demandAnalysis", fields.getOrDefault("Winning.Demand.Analysis", ""));
        out.put("tags", fields.getOrDefault("System.Tags", ""));
        out.put("iterationPath", fields.getOrDefault("System.IterationPath", ""));
        out.put("url", workItem.getOrDefault("url", ""));
        out.put("relations", workItem.getOrDefault("relations", List.of()));
        return out;
    }

    public static List<Map<String, Object>> formatAll(List<Map<String, Object>> items) {
        return items.stream().map(TfsWorkItemHelper::formatWorkItem).toList();
    }

    private static String formatIdentity(Object identity) {
        if (identity == null) {
            return "未分配";
        }
        if (identity instanceof String s) {
            return s;
        }
        if (identity instanceof Map<?, ?> raw) {
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) raw;
            String dn = String.valueOf(m.getOrDefault("displayName", ""));
            String un = String.valueOf(m.getOrDefault("uniqueName", ""));
            if (!dn.isBlank() && !un.isBlank()) {
                return dn + " <" + un + ">";
            }
            return !dn.isBlank() ? dn : un;
        }
        return String.valueOf(identity);
    }

    public static String resolveWorkItemType(String type) {
        return TfsConstants.WORK_ITEM_TYPE_MAP.getOrDefault(type, type);
    }

    public static String resolveState(String state) {
        return TfsConstants.STATE_MAP.getOrDefault(state, state);
    }

    public static List<Map<String, Object>> patchField(String field, Object value) {
        List<Map<String, Object>> doc = new ArrayList<>();
        doc.add(Map.of("op", "add", "path", "/fields/" + field, "value", value));
        return doc;
    }
}
