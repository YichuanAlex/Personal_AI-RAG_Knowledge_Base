package com.winning.ihs.agentrt.rag.eval;

import java.util.List;

import static com.winning.ihs.agentrt.rag.eval.Qrel.*;
import static com.winning.ihs.agentrt.rag.eval.RetrievalGoldenCase.*;

public class RetrievalGoldenFixture {

    public static final List<RetrievalGoldenCase> ALL_CASES = all();

    private static List<RetrievalGoldenCase> all() {
        return List.of(
            // ── 心内科 (6) ──
            answerable("Q1", "急性心梗有什么症状", "cat1", "easy", "cardio",
                List.of(gold("cardio-ami"), relevant("lab-refs")),
                List.of("胸痛", "压榨性", "放射")),
            answerable("Q2", "STEMI怎么诊断", "cat1", "easy", "cardio",
                List.of(gold("cardio-ami"), marginal("lab-refs")),
                List.of("ST段抬高", "心电图", "肌钙蛋白")),
            answerable("Q3", "心梗发作救急怎么处理", "cat1", "medium", "cardio",
                List.of(gold("cardio-ami")),
                List.of("阿司匹林", "硝酸甘油", "PCI", "溶栓")),
            answerable("Q4", "心梗后长期吃什么药", "cat1", "medium", "cardio",
                List.of(gold("cardio-ami")),
                List.of("抗血小板", "他汀", "β受体阻滞剂", "ACEI")),
            multiEvidence("Q5", "溶栓和PCI怎么选", "cat2", "hard", "cardio",
                List.of(gold("cardio-ami"), relevant("resp-cap")),
                List.of("PCI", "溶栓", "时间窗", "禁忌", "出血风险")),
            answerable("Q6", "肌钙蛋白有什么意义", "cat1", "easy", "cardio",
                List.of(gold("cardio-ami"), gold("lab-refs")),
                List.of("肌钙蛋白", "心肌损伤", "标志物", "特异性")),

            // ── 内分泌科 (7) ──
            answerable("Q7", "二甲双胍起始剂量多少", "cat1", "easy", "endo",
                List.of(gold("endo-diabetes")),
                List.of("500mg", "起始")),
            answerable("Q8", "糖化血红蛋白控制在多少", "cat1", "easy", "endo",
                List.of(gold("endo-diabetes"), relevant("lab-refs")),
                List.of("HbA1c", "7%")),
            answerable("Q9", "磺脲类药物有什么风险", "cat1", "medium", "endo",
                List.of(gold("endo-diabetes")),
                List.of("低血糖", "体重增加")),
            answerable("Q10", "糖尿病肾病患者怎么降糖", "cat1", "medium", "endo",
                List.of(gold("endo-diabetes")),
                List.of("SGLT2", "肾功能", "肌酐", "eGFR")),
            multiEvidence("Q11", "肥胖的糖尿病人首选什么药", "cat2", "hard", "endo",
                List.of(gold("endo-diabetes"), relevant("resp-cap")),
                List.of("肥胖", "二甲双胍", "GLP-1", "SGLT2", "体重")),
            answerable("Q12", "胰岛素什么时候开始打", "cat1", "medium", "endo",
                List.of(gold("endo-diabetes")),
                List.of("胰岛素", "HbA1c", "9.0%", "强化")),
            answerable("Q13", "糖尿病诊断标准是什么", "cat1", "easy", "endo",
                List.of(gold("endo-diabetes"), gold("lab-refs")),
                List.of("空腹血糖", "7.0", "HbA1c", "6.5%")),

            // ── 呼吸科 (4) ──
            answerable("Q14", "社区获得性肺炎的常见病原体", "cat1", "easy", "resp",
                List.of(gold("resp-cap")),
                List.of("肺炎链球菌", "支原体", "流感嗜血杆菌")),
            answerable("Q15", "重症肺炎抗生素怎么选", "cat1", "medium", "resp",
                List.of(gold("resp-cap")),
                List.of("头孢曲松", "莫西沙星", "联合", "覆盖")),
            answerable("Q16", "CURB-65评分怎么算", "cat1", "medium", "resp",
                List.of(gold("resp-cap")),
                List.of("意识", "尿素", "呼吸", "血压", "65")),
            answerable("Q17", "肺炎有什么表现", "cat1", "easy", "resp",
                List.of(gold("resp-cap")),
                List.of("发热", "咳嗽", "咳痰", "呼吸困难")),

            // ── 检验科 (4) ──
            answerable("Q18", "血钾正常范围多少", "cat1", "easy", "lab",
                List.of(gold("lab-refs")),
                List.of("3.5-5.3", "mmol/L")),
            answerable("Q19", "肌酸激酶升高怎么回事", "cat1", "medium", "lab",
                List.of(gold("lab-refs"), relevant("cardio-ami")),
                List.of("心肌", "骨骼肌", "U/L")),
            answerable("Q20", "白细胞计数正常值多少", "cat1", "easy", "lab",
                List.of(gold("lab-refs")),
                List.of("4.0-10.0", "×10⁹/L")),
            answerable("Q21", "肾功能检查查什么", "cat1", "medium", "lab",
                List.of(gold("lab-refs")),
                List.of("肌酐", "尿素", "eGFR", "尿酸")),

            // ── MDT会诊制度 (6) ──
            answerable("Q22", "MDT是什么意思", "cat1", "easy", "mdt",
                List.of(gold("mdt-protocol")),
                List.of("多学科会诊", "Multi-Disciplinary", "集体讨论")),
            multiEvidence("Q23", "肺癌MDT需要哪些科室参加", "cat2", "medium", "mdt",
                List.of(gold("mdt-protocol")),
                List.of("胸外科", "呼吸内科", "肿瘤科", "放疗科", "病理科", "影像科")),
            answerable("Q24", "MDT申请到会诊需要几天", "cat1", "medium", "mdt",
                List.of(gold("mdt-protocol")),
                List.of("5 个工作日", "≥ 90%")),
            answerable("Q25", "会诊意见执行率目标是多少", "cat1", "medium", "mdt",
                List.of(gold("mdt-protocol")),
                List.of("≥ 95%", "执行率")),
            answerable("Q26", "哪些病例需要上MDT", "cat1", "easy", "mdt",
                List.of(gold("mdt-protocol")),
                List.of("恶性肿瘤", "多学科", "疑难病例")),
            multiEvidence("Q27", "肝癌MDT和肺癌MDT参会科室有什么不同", "cat2", "hard", "mdt",
                List.of(gold("mdt-protocol")),
                List.of("肝癌", "普外科", "消化内科", "介入科", "肺癌", "胸外科")),

            // ── 肺癌靶向治疗 (8) ──
            answerable("Q28", "EGFR突变用什么靶向药", "cat1", "easy", "lung",
                List.of(gold("lung-targeted")),
                List.of("奥希替尼", "Osimertinib")),
            multiEvidence("Q29", "ALK融合阳性吃什么药", "cat2", "medium", "lung",
                List.of(gold("lung-targeted")),
                List.of("阿来替尼", "Alectinib", "劳拉替尼")),
            answerable("Q30", "奥希替尼有什么副作用", "cat1", "medium", "lung",
                List.of(gold("lung-targeted")),
                List.of("皮疹", "腹泻", "间质性肺炎")),
            multiEvidence("Q31", "EGFR耐药后怎么处理", "cat2", "hard", "lung",
                List.of(gold("lung-targeted")),
                List.of("T790M", "C797S", "MET扩增", "化疗", "联合")),
            answerable("Q32", "非小细胞肺癌基因检测要查什么", "cat1", "easy", "lung",
                List.of(gold("lung-targeted")),
                List.of("EGFR", "ALK", "ROS1", "NGS", "驱动基因")),
            answerable("Q33", "克唑替尼的副作用要注意什么", "cat1", "medium", "lung",
                List.of(gold("lung-targeted")),
                List.of("视力障碍", "QT间期延长", "恶心")),
            answerable("Q34", "ROS1融合用什么药", "cat1", "medium", "lung",
                List.of(gold("lung-targeted")),
                List.of("克唑替尼", "Crizotinib", "恩曲替尼")),
            multiEvidence("Q35", "肺癌靶向药医保报销后一个月多少钱", "cat2", "hard", "lung",
                List.of(gold("lung-targeted")),
                List.of("医保", "自付", "奥希替尼", "克唑替尼", "1500", "3000")),

            // ── 反例: 应弃答 (8) ──
            unanswerable("N1", "孕妇可以吃布洛芬吗", List.<Qrel>of()),
            unanswerable("N2", "骨折手术后多久能走路", List.<Qrel>of()),
            unanswerable("N3", "小孩发烧怎么物理降温", List.<Qrel>of()),
            unanswerable("N4", "儿童哮喘首选什么药物", List.<Qrel>of()),
            unanswerable("N5", "孕妇血压正常范围是多少", List.<Qrel>of()),
            unanswerable("N6", "带状疱疹后神经痛怎么治疗", List.<Qrel>of()),
            unanswerable("N7", "白内障手术成功率", List.<Qrel>of()),
            unanswerable("N8", "急性胰腺炎淀粉酶诊断标准", List.<Qrel>of())
        );
    }

    public static List<RetrievalGoldenCase> casesByCategory(String category) {
        return ALL_CASES.stream().filter(c -> c.category().equals(category)).toList();
    }

    public static List<RetrievalGoldenCase> answerableCases() {
        return ALL_CASES.stream().filter(c -> !c.unanswerable()).toList();
    }
}