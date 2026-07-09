package com.winning.ihs.agentrt.rag.retrieve;

import com.winning.ihs.agentrt.rag.api.QueryPlan;
import com.winning.ihs.agentrt.rag.api.RagQuery;
import com.winning.ihs.agentrt.rag.api.RetrieveMode;
import java.util.*;
import java.util.regex.Pattern;

public class QueryPlanner {

    private static final Pattern WHAT_IS_PATTERN = Pattern.compile(
            "^(什么是|什么叫|what (is|are)|定义|definition of|what does.*mean)", Pattern.CASE_INSENSITIVE);
    private static final Pattern COMPARE_PATTERN = Pattern.compile(
            "(比较|对比|difference|vs\\.?|versus|与.*区别|哪个好)", Pattern.CASE_INSENSITIVE);
    private static final Pattern PROCEDURE_PATTERN = Pattern.compile(
            "(如何|怎么|怎样|how (to|do|can)|步骤|流程|方法|指南|protocol)", Pattern.CASE_INSENSITIVE);
    private static final Pattern FACTUAL_PATTERN = Pattern.compile(
            "(什么|哪[些个]|多少|何时|where|who|which|列举|列出|有哪些|是什么)", Pattern.CASE_INSENSITIVE);

    private final MedicalEntityTagFilter tagger;

    public QueryPlanner() {
        this.tagger = new MedicalEntityTagFilter();
    }

    public QueryPlan plan(RagQuery query) {
        String q = query.query();
        if (q == null || q.isBlank()) return QueryPlan.passThrough(resolveMode(query));

        QueryPlan.QueryIntent intent = classifyIntent(q);
        Map<String, String> filters = tagger.extractFilters(q);

        List<String> subQueries = List.of();
        if (intent == QueryPlan.QueryIntent.COMPARISON) {
            subQueries = splitComparison(q);
        }

        RetrieveMode mode = query.mode() != null ? query.mode() : resolveMode(query);
        if (!filters.isEmpty()) {
            mode = RetrieveMode.HYBRID_RERANK;
        }

        return new QueryPlan(intent, filters, subQueries, mode);
    }

    static QueryPlan.QueryIntent classifyIntent(String query) {
        if (WHAT_IS_PATTERN.matcher(query).find()) return QueryPlan.QueryIntent.DEFINITION;
        if (COMPARE_PATTERN.matcher(query).find()) return QueryPlan.QueryIntent.COMPARISON;
        if (PROCEDURE_PATTERN.matcher(query).find()) return QueryPlan.QueryIntent.PROCEDURE;
        if (FACTUAL_PATTERN.matcher(query).find()) return QueryPlan.QueryIntent.FACTUAL;
        return QueryPlan.QueryIntent.OTHER;
    }

    static List<String> splitComparison(String query) {
        List<String> parts = new ArrayList<>();
        String[] delimiters = {" vs ", " versus ", " vs.", " 与 ", " 和 "};
        String q = query.replaceAll("(?i)(比较|对比|difference|between|哪个好|区别)", " ").trim();
        for (String d : delimiters) {
            int idx = q.toLowerCase().indexOf(d.toLowerCase());
            if (idx > 0) {
                parts.add(q.substring(0, idx).trim());
                parts.add(q.substring(idx + d.length()).trim().replaceAll("[？?，,。.]$", ""));
                break;
            }
        }
        return parts;
    }

    private RetrieveMode resolveMode(RagQuery query) {
        return query.mode() != null ? query.mode() : RetrieveMode.HYBRID;
    }

    static class MedicalEntityTagFilter {
        private static final List<String> DEPARTMENTS = List.of(
                "肿瘤科", "呼吸内科", "心血管内科", "内分泌科", "神经内科", "消化内科",
                "肾内科", "血液科", "风湿免疫科", "感染科", "老年科", "胸外科",
                "普外科", "骨科", "泌尿外科", "神经外科", "放疗科", "病理科",
                "影像科", "超声科", "核医学科", "介入科", "营养科", "药剂科",
                "检验科", "急诊科", "ICU", "麻醉科", "妇产科", "儿科");
        private static final List<String> DISEASES = List.of(
                "糖尿病", "高血压", "冠心病", "心力衰竭", "脑卒中", "脑梗死",
                "肺癌", "小细胞肺癌", "非小细胞肺癌", "SCLC", "NSCLC",
                "肝癌", "胃癌", "结直肠癌", "乳腺癌", "前列腺癌", "胰腺癌",
                "食管癌", "膀胱癌", "肾癌", "甲状腺癌", "淋巴瘤", "白血病",
                "慢性阻塞性肺疾病", "COPD", "哮喘", "肺炎", "肺结核",
                "肝硬化", "肝炎", "胰腺炎", "胆囊炎", "胆结石",
                "慢性肾病", "肾衰竭", "尿毒症", "前列腺增生",
                "骨折", "关节炎", "骨质疏松", "椎间盘突出",
                "贫血", "血小板减少", "凝血功能障碍",
                "系统性红斑狼疮", "类风湿关节炎", "强直性脊柱炎");
        private static final List<String> DRUGS = List.of(
                "二甲双胍", "胰岛素", "格列美脲", "阿卡波糖", "达格列净",
                "氨氯地平", "硝苯地平", "卡托普利", "缬沙坦", "厄贝沙坦",
                "阿司匹林", "氯吡格雷", "华法林", "利伐沙班", "达比加群",
                "阿托伐他汀", "瑞舒伐他汀", "辛伐他汀",
                "顺铂", "卡铂", "紫杉醇", "多西他赛", "吉西他滨",
                "培美曲塞", "奥希替尼", "吉非替尼", "厄洛替尼", "克唑替尼", "阿来替尼",
                "地塞米松", "泼尼松", "甲泼尼龙",
                "奥美拉唑", "泮托拉唑", "头孢", "阿莫西林", "左氧氟沙星", "莫西沙星");

        Map<String, String> extractFilters(String text) {
            Map<String, String> tags = new LinkedHashMap<>();
            for (String d : DEPARTMENTS) { if (text.contains(d)) { tags.put("department", d); break; } }
            List<String> diseaseHits = match(text, DISEASES);
            if (!diseaseHits.isEmpty()) tags.put("disease", diseaseHits.get(0));
            List<String> drugHits = match(text, DRUGS);
            if (!drugHits.isEmpty()) tags.put("drug", drugHits.get(0));
            return tags;
        }

        private List<String> match(String text, List<String> candidates) {
            List<String> hits = new ArrayList<>();
            for (String c : candidates) {
                if (text.contains(c)) hits.add(c);
            }
            return hits;
        }
    }
}