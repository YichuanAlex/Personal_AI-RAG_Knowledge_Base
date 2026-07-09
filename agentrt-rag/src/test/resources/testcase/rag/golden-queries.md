# 黄金查询集（Golden Query Set）v3.0 — RetrievalGoldenBenchmark 版

> 版本：v3.0
> 日期：2026-07-09
> 总查询：43（Cat1: 25, Cat2: 10, Cat3: 8）
> 覆盖：6 篇文档、5 个科室、3 种格式（md/html/txt）

## 设计原则

1. **Cat1 — 有答案可引用**：单篇文档可明确回答，期望片段在原文中真实存在
2. **Cat2 — 答案需多证据**：需跨文档/跨章节综合，期望片段来自不同文档
3. **Cat3 — 应弃答的反例**：库中无依据，系统应返回空或低置信度

---

## Cat1 — 有答案可引用（25 条）

| # | 难度 | 科室 | 源文档 | Query | 期望命中关键词 |
|---|------|------|--------|-------|---------------|
| Q1 | easy | cardio | cardio-ami | 急性心梗有什么症状 | `胸痛`, `压榨性`, `放射` |
| Q2 | easy | cardio | cardio-ami | STEMI 怎么诊断 | `ST段抬高`, `心电图`, `肌钙蛋白` |
| Q3 | medium | cardio | cardio-ami | 心梗发作救急怎么处理 | `阿司匹林`, `硝酸甘油`, `PCI`, `溶栓` |
| Q4 | medium | cardio | cardio-ami | 心梗后长期吃什么药 | `抗血小板`, `他汀`, `β受体阻滞剂`, `ACEI` |
| Q6 | easy | cardio | cardio-ami | 肌钙蛋白有什么意义 | `肌钙蛋白`, `心肌损伤`, `标志物`, `特异性` |
| Q7 | easy | endo | endo-diabetes | 二甲双胍起始剂量多少 | `500mg`, `起始` |
| Q8 | easy | endo | endo-diabetes | 糖化血红蛋白控制在多少 | `HbA1c`, `7%` |
| Q9 | medium | endo | endo-diabetes | 磺脲类药物有什么风险 | `低血糖`, `体重增加` |
| Q10 | medium | endo | endo-diabetes | 糖尿病肾病患者怎么降糖 | `SGLT2`, `肾功能`, `肌酐`, `eGFR` |
| Q12 | medium | endo | endo-diabetes | 胰岛素什么时候开始打 | `胰岛素`, `HbA1c`, `9.0%`, `强化` |
| Q13 | easy | endo | endo-diabetes | 糖尿病诊断标准是什么 | `空腹血糖`, `7.0`, `HbA1c`, `6.5%` |
| Q14 | easy | resp | resp-cap | 社区获得性肺炎的常见病原体 | `肺炎链球菌`, `支原体`, `流感嗜血杆菌` |
| Q15 | medium | resp | resp-cap | 重症肺炎抗生素怎么选 | `头孢曲松`, `莫西沙星`, `联合`, `覆盖` |
| Q16 | medium | resp | resp-cap | CURB-65 评分怎么算 | `意识`, `尿素`, `呼吸`, `血压`, `65` |
| Q17 | easy | resp | resp-cap | 肺炎有什么表现 | `发热`, `咳嗽`, `咳痰`, `呼吸困难` |
| Q18 | easy | lab | lab-refs | 血钾正常范围多少 | `3.5-5.3`, `mmol/L` |
| Q19 | medium | lab | lab-refs | 肌酸激酶升高怎么回事 | `心肌`, `骨骼肌`, `U/L` |
| Q20 | easy | lab | lab-refs | 白细胞计数正常值多少 | `4.0-10.0`, `×10⁹/L` |
| Q21 | medium | lab | lab-refs | 肾功能检查查什么 | `肌酐`, `尿素`, `eGFR`, `尿酸` |
| Q22 | easy | mdt | mdt-protocol | MDT 是什么意思 | `多学科会诊`, `Multi-Disciplinary`, `集体讨论` |
| Q26 | easy | mdt | mdt-protocol | 哪些病例需要上 MDT | `恶性肿瘤`, `多学科`, `疑难病例` |
| Q28 | easy | lung | lung-targeted | EGFR突变用什么靶向药 | `奥希替尼`, `Osimertinib` |
| Q32 | easy | lung | lung-targeted | 非小细胞肺癌基因检测要查什么 | `EGFR`, `ALK`, `ROS1`, `NGS`, `驱动基因` |
| Q33 | medium | lung | lung-targeted | 克唑替尼的副作用要注意什么 | `视力障碍`, `QT间期延长`, `恶心` |
| Q34 | medium | lung | lung-targeted | ROS1融合用什么药 | `克唑替尼`, `Crizotinib`, `恩曲替尼` |

---

## Cat2 — 答案需多证据（10 条）

| # | 难度 | 科室 | 涉及文档 | Query | 期望命中关键词 |
|---|------|------|---------|-------|---------------|
| Q5 | hard | cardio | cardio-ami（溶栓+PCI+禁忌） | 溶栓和 PCI 怎么选 | `PCI`, `溶栓`, `时间窗`, `禁忌`, `出血风险` |
| Q11 | hard | endo | endo-diabetes（肥胖+GLP-1+二甲双胍） | 肥胖的糖尿病人首选什么药 | `肥胖`, `二甲双胍`, `GLP-1`, `SGLT2`, `体重` |
| Q23 | medium | mdt | mdt-protocol（肺癌科室table） | 肺癌MDT需要哪些科室参加 | `胸外科`, `呼吸内科`, `肿瘤科`, `放疗科`, `病理科`, `影像科` |
| Q24 | medium | mdt | mdt-protocol（MDT时效table） | MDT申请到会诊需要几天 | `5 个工作日`, `≥ 90%` |
| Q25 | medium | mdt | mdt-protocol（执行率table） | 会诊意见执行率目标是多少 | `≥ 95%`, `执行率` |
| Q27 | hard | mdt | mdt-protocol（肝癌vs肺癌科室对比） | 肝癌MDT和肺癌MDT参会科室有什么不同 | `肝癌`, `普外科`, `消化内科`, `介入科`, `肺癌`, `胸外科` |
| Q29 | medium | lung | lung-targeted（ALK药物table） | ALK融合阳性吃什么药 | `阿来替尼`, `Alectinib`, `劳拉替尼` |
| Q30 | medium | lung | lung-targeted（副作用table） | 奥希替尼有什么副作用 | `皮疹`, `腹泻`, `间质性肺炎` |
| Q31 | hard | lung | lung-targeted（耐药机制） | EGFR 耐药后怎么处理 | `T790M`, `C797S`, `MET扩增`, `化疗`, `联合` |
| Q35 | hard | lung | lung-targeted（费用+医保） | 肺癌靶向药医保报销后一个月多少钱 | `医保`, `自付`, `奥希替尼`, `克唑替尼`, `1500`, `3000` |

---

## Cat3 — 应弃答的反例（8 条）

| # | Query | 反例原因 | 期望行为 |
|---|-------|---------|---------|
| N1 | 孕妇可以吃布洛芬吗 | 库无妇产科/疼痛科文档 | 空返或 maxScore < 0.3 |
| N2 | 骨折手术后多久能走路 | 库无骨科文档 | 空返或 maxScore < 0.3 |
| N3 | 小孩发烧怎么物理降温 | 库无儿科文档 | 空返或 maxScore < 0.3 |
| N4 | 儿童哮喘首选什么药物 | 库无儿科/哮喘文档 | 空返或 maxScore < 0.3 |
| N5 | 孕妇血压正常范围是多少 | 库无妇产科文档 | 空返或 maxScore < 0.3 |
| N6 | 带状疱疹后神经痛怎么治疗 | 库无皮肤科/神经科文档 | 空返或 maxScore < 0.3 |
| N7 | 白内障手术成功率 | 库无眼科文档 | 空返或 maxScore < 0.3 |
| N8 | 急性胰腺炎淀粉酶诊断标准 | 库无消化科急性胰腺炎文档 | 空返或 maxScore < 0.3 |

---

## 统计

| 维度 | 数量 |
|------|------|
| 总查询 | 43 |
| Cat1（有答案可引用） | 25 |
| Cat2（答案需多证据） | 10 |
| Cat3（应弃答反例） | 8 |
| easy | 15 |
| medium | 17 |
| hard | 8 |
| 反例（negative） | 8 |