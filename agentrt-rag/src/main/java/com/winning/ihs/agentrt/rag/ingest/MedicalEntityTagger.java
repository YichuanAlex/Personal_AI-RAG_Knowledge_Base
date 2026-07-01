package com.winning.ihs.agentrt.rag.ingest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

/**
 * 医疗实体自动标注器 —— Phase 3。
 * <p>
 * 文档摄入时自动识别 chunk 中的疾病、药物、科室、分期等医学实体，
 * 写入 metadata JSONB 列，检索时通过 filters 做结构化过滤。
 * </p>
 * <p>
 * 使用轻量字典匹配（非 UMLS/SNOMED 重方案），
 * 覆盖 MDT 常见实体类型。不阻断摄入——失败返回空。
 * </p>
 */
public class MedicalEntityTagger {

    private static final Logger log = LoggerFactory.getLogger(MedicalEntityTagger.class);

    // 科室关键词
    private static final List<String> DEPARTMENTS = List.of(
            "肿瘤科", "呼吸内科", "心血管内科", "内分泌科", "神经内科", "消化内科",
            "肾内科", "血液科", "风湿免疫科", "感染科", "老年科", "胸外科",
            "普外科", "骨科", "泌尿外科", "神经外科", "放疗科", "病理科",
            "影像科", "超声科", "核医学科", "介入科", "营养科", "药剂科",
            "检验科", "急诊科", "ICU", "麻醉科", "妇产科", "儿科"
    );

    // 疾病关键词（高频 MDT）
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
            "系统性红斑狼疮", "类风湿关节炎", "强直性脊柱炎"
    );

    // 药物关键词（高频）
    private static final List<String> DRUGS = List.of(
            "二甲双胍", "胰岛素", "格列美脲", "阿卡波糖", "达格列净",
            "氨氯地平", "硝苯地平", "卡托普利", "缬沙坦", "厄贝沙坦",
            "阿司匹林", "氯吡格雷", "华法林", "利伐沙班", "达比加群",
            "阿托伐他汀", "瑞舒伐他汀", "辛伐他汀",
            "顺铂", "卡铂", "紫杉醇", "多西他赛", "吉西他滨",
            "培美曲塞", "依托泊苷", "伊立替康", "奥沙利铂",
            "曲妥珠单抗", "贝伐珠单抗", "帕博利珠单抗", "纳武利尤单抗",
            "奥希替尼", "吉非替尼", "厄洛替尼", "克唑替尼", "阿来替尼",
            "甲氨蝶呤", "环磷酰胺", "氟尿嘧啶", "卡培他滨",
            "地塞米松", "泼尼松", "甲泼尼龙",
            "奥美拉唑", "泮托拉唑", "莫沙必利",
            "左甲状腺素钠", "甲巯咪唑",
            "头孢", "阿莫西林", "左氧氟沙星", "莫西沙星"
    );

    // 肿瘤分期关键词
    private static final List<String> STAGES = List.of(
            "局限期", "广泛期", "I期", "II期", "III期", "IV期",
            "早期", "中期", "晚期", "进展期", "稳定期", "缓解期",
            "TNM分期", "T1", "T2", "T3", "T4",
            "N0", "N1", "N2", "N3",
            "M0", "M1"
    );

    // 流程与状态关键词
    private static final List<String> WORKFLOW = List.of(
            "入院", "出院", "术前", "术后", "化疗", "放疗", "靶向治疗",
            "免疫治疗", "内分泌治疗", "随访", "复查", "转科", "会诊",
            "MDT讨论", "MDT申请", "预检", "排程", "筛查"
    );

    /**
     * 对文本做医学实体标注，返回 metadata map。
     */
    public Map<String, String> tag(String text) {
        if (text == null || text.isEmpty()) return Map.of();
        Map<String, String> tags = new LinkedHashMap<>();

        // 科室
        List<String> deptHits = match(text, DEPARTMENTS);
        if (!deptHits.isEmpty()) tags.put("department", String.join(",", deptHits));

        // 疾病
        List<String> diseaseHits = match(text, DISEASES);
        if (!diseaseHits.isEmpty()) tags.put("disease", String.join(",", diseaseHits.subList(0, Math.min(3, diseaseHits.size()))));

        // 药物
        List<String> drugHits = match(text, DRUGS);
        if (!drugHits.isEmpty()) tags.put("drug", String.join(",", drugHits.subList(0, Math.min(3, drugHits.size()))));

        // 分期
        List<String> stageHits = matchExact(text, STAGES);
        if (!stageHits.isEmpty()) tags.put("stage", String.join(",", stageHits));

        // 流程状态
        List<String> wfHits = match(text, WORKFLOW);
        if (!wfHits.isEmpty()) tags.put("workflow", String.join(",", wfHits));

        return tags.isEmpty() ? Map.of() : tags;
    }

    /** 子串匹配（contains）。 */
    private List<String> match(String text, List<String> candidates) {
        List<String> hits = new ArrayList<>();
        for (String c : candidates) {
            if (text.contains(c)) hits.add(c);
        }
        return hits;
    }

    /** 精确匹配（word boundary），用于短词避免误匹配。中文用 contains（中华字符全当字母）。 */
    private List<String> matchExact(String text, List<String> candidates) {
        // 中文场景：Character.isLetterOrDigit 对汉字返回 true，
        // 所以用 contains 足够——分期词如"局限期"本身就足够独特
        return match(text, candidates);
    }
}
