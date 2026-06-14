package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.find.engine.SearchDocument;

import java.util.Locale;
import java.util.Map;

/**
 * REST 检索场景加权 — 在用户 query 表达「科室列表/有多少科室」等意图时，
 * 提升主数据/排班/门诊科室类接口，压低仅 path 含 dept 的财务/物料误命中。
 */
public final class RestSearchIntentBoost {

    private static final double BOOST_UNIT = 0.8;

    private RestSearchIntentBoost() {}

    /** 是否像「查科室列表 / 有多少科室 / 科室信息」类 query */
    public static boolean isDeptListIntent(String query) {
        if (query == null || query.isBlank()) {
            return false;
        }
        String q = query.trim();
        String lower = q.toLowerCase(Locale.ROOT);
        if (q.contains("科室")) {
            if (q.contains("基数药") || q.contains("科室参数") || q.contains("发退药")) {
                return false;
            }
            return true;
        }
        if (lower.contains("department") || lower.contains(" dept ")
                || lower.startsWith("dept ") || lower.endsWith(" dept")
                || lower.contains("dept_list") || lower.contains("dept_all")
                || lower.contains("admin_department")) {
            return true;
        }
        return false;
    }

    /**
     * 科室列表意图下的 L4 附加分（0 表示不加权）。
     * rank 越高越优先，来自生产 catalog 中常见科室查询接口路径规律。
     */
    public static double deptListBoost(SearchDocument document) {
        if (document == null) {
            return 0;
        }
        Map<String, String> fields = document.getFields();
        if (fields == null || fields.isEmpty()) {
            return 0;
        }
        String path = nullToEmpty(fields.get("path")).toLowerCase(Locale.ROOT);
        String description = nullToEmpty(fields.get("description"));
        String operationId = nullToEmpty(fields.get("operationId")).toLowerCase(Locale.ROOT);
        String text = nullToEmpty(document.getText());

        int rank = rankDeptListCandidate(path, description, operationId, text);
        if (rank <= 0) {
            return 0;
        }
        return rank * BOOST_UNIT;
    }

    /** 科室列表意图下，对「仅 path 带 dept、语义非科室列表」的误命中降权 */
    public static double deptListPenalty(SearchDocument document) {
        if (document == null) {
            return 0;
        }
        Map<String, String> fields = document.getFields();
        if (fields == null) {
            return 0;
        }
        String path = nullToEmpty(fields.get("path")).toLowerCase(Locale.ROOT);
        String description = nullToEmpty(fields.get("description"));

        if (rankDeptListCandidate(path, description,
                nullToEmpty(fields.get("operationId")).toLowerCase(Locale.ROOT),
                nullToEmpty(document.getText())) > 0) {
            return 0;
        }
        if (!path.contains("dept") && !path.contains("department")) {
            return 0;
        }
        if (path.contains("admin_department")
                || path.contains("dept_list_by_schedule")
                || path.contains("clinical_business_unit")
                || path.contains("outpatient_unit")) {
            return 0;
        }
        if (description.contains("科室列表") || description.contains("全部科室")
                || description.contains("行政科室") || description.contains("查询科室")) {
            return 0;
        }
        if (path.contains("by_dept") || path.contains("by_bu_org")
                || path.contains("pharmacy") || path.contains("finance_mdm")
                || path.contains("material_") || path.contains("rehabilitation_filing")) {
            return 40 * BOOST_UNIT;
        }
        return 20 * BOOST_UNIT;
    }

    /** 泛科室列表/信息 query（非门诊）时，优先行政主数据接口，压低翻拍/门诊专用接口 */
    public static double deptListQueryAdjust(String query, SearchDocument document) {
        if (query == null || !isDeptListIntent(query) || query.contains("门诊")) {
            return 0;
        }
        Map<String, String> fields = document.getFields();
        if (fields == null) {
            return 0;
        }
        String path = nullToEmpty(fields.get("path")).toLowerCase(Locale.ROOT);
        String description = nullToEmpty(fields.get("description"));
        String blob = description + " " + nullToEmpty(document.getText());

        if (path.contains("admin_department") || blob.contains("行政科室")) {
            return 50;
        }
        if ((blob.contains("门诊科室") || path.contains("case_history") || path.contains("photo_copy"))
                && path.contains("outpatient_unit")) {
            return -55;
        }
        return 0;
    }

    static int rankDeptListCandidate(String path, String description, String operationId, String text) {
        String blob = description + " " + text;
        if (path.contains("admin_department_tree/query/all_by_example")
                || operationId.contains("queryadmindepartmentallbyexample")
                || blob.contains("行政科室列表")) {
            return 100;
        }
        if (path.contains("admin_department") && path.contains("/query")
                && !path.contains("admin_department_tree/query/all_by_example")) {
            return 93;
        }
        if (path.contains("dept_list_by_schedule_empl_auth/query/by_example")
                || blob.contains("排班权限") && blob.contains("科室")) {
            return 95;
        }
        if (path.contains("outpatient_unit/query/by_example")
                && (blob.contains("门诊科室") || blob.contains("科室列表"))) {
            return 90;
        }
        if (path.contains("clinical_business_unit/query")
                || path.contains("orgnization/clinical_business_unit/query")) {
            return 88;
        }
        if (path.contains("all_dept/query") && blob.contains("全部科室")) {
            return 85;
        }
        if (blob.contains("查询全部科室") || blob.contains("查询全部就诊科室")) {
            return 82;
        }
        if (path.contains("cooperation_basic/dept_all/query")
                || path.contains("dept_all/query/by")) {
            return 80;
        }
        if (path.contains("dept_list") && blob.contains("科室")) {
            return 78;
        }
        if (blob.contains("科室列表") || blob.contains("查询科室")) {
            return 70;
        }
        return 0;
    }

    private static String nullToEmpty(String value) {
        return value != null ? value : "";
    }
}
