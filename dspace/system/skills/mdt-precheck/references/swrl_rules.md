# SWRL 规则摘要

## SWRL 规则 → 本摘要映射

| 摘要章节 | SWRL Rule ID | SWRL 规则名 |
|---------|-------------|------------|
| 6.1 时效性：实验室检查 | `#Rule_Lab_Timeliness_Check` | 实验室检查时效检查 |
| 6.1 时效性：胸部强化CT | `#Rule_CT_Timeliness_Check` | 胸部强化CT时效检查 |
| 6.1 时效性：病理报告 | `#Rule_Pathology_Timeliness_Check` | 病理报告时效检查 |
| 6.1 时效性：基因检测 | `#Rule_Genetic_Timeliness_Check` | 基因检测报告时效检查 |
| 6.2 完整性：SCLC | `#Rule_SCLC_Document_Completeness` / `#Rule_SCLC_Document_Complete` | SCLC资料完整性检查/完整判定 |
| 6.2 完整性：NSCLC | `#Rule_NSCLC_Document_Completeness` / `#Rule_NSCLC_Document_Complete` | NSCLC资料完整性检查/完整判定 |
| 6.2 完整性：良性肿瘤 | `#Rule_Benign_Tumor_Document_Completeness` / `#Rule_Benign_Tumor_Document_Complete` | 肺部良性肿瘤资料完整性检查/完整判定 |

## 6.1 资料时效性规则

判断逻辑：`报告审核日期距今天数 > 阈值 → 标记 NeedVerification`

| 资料类型 | 时效阈值 | SWRL Rule ID |
|---------|---------|-------------|
| 实验室检查（LabResults） | **30天** | `#Rule_Lab_Timeliness_Check` |
| 胸部强化CT（ChestCT） | **90天** | `#Rule_CT_Timeliness_Check` |
| 病理报告（PathologyReport） | **180天** | `#Rule_Pathology_Timeliness_Check` |
| 基因检测（GeneticTest） | **365天** | `#Rule_Genetic_Timeliness_Check` |

**资料日期来源**：优先使用 `query_medtech_report_list` 返回的报告审核日期；若无报告数据，从患者画像 `examinationResults` 中提取"审核日期"字段。

**判定结果**：
- 通过（Pass）：资料存在且在时效内
- 需核实（NeedVerification）：资料存在但超过时效阈值
- 缺失（Missing）：资料不存在

## 6.2 资料完整性规则

判断逻辑：根据诊断匹配病种 → 检查必需资料是否齐全 → 缺失任一项则标记 Incomplete

| 病种 | 必需资料 | SWRL Rule ID |
|------|---------|-------------|
| **SCLC**（小细胞肺癌） | 胸部强化CT + 病理报告 + 基因检测 | `#Rule_SCLC_Document_Completeness` |
| **NSCLC**（非小细胞肺癌） | 胸部强化CT + 病理报告 | `#Rule_NSCLC_Document_Completeness` |
| **BenignLungTumor**（肺部良性肿瘤） | 胸部CT + 病理报告 | `#Rule_Benign_Tumor_Document_Completeness` |

**判定结果**：
- 完整（Complete）：所有必需资料均存在 → 进入 Step 3b 生成讨论问题清单
- 不完整（Incomplete）：缺失任一必需资料 → 进入 Step 3a 输出缺失提醒

### 病种匹配规则

从会诊申请 `initialDiagnosisName` + 患者画像 `conditionSummary` 提取诊断关键词：

| 关键词 | 匹配病种 |
|--------|---------|
| 小细胞癌、SCLC、小细胞肺癌 | SCLC |
| 鳞状细胞癌、腺癌、大细胞癌、NSCLC、非小细胞肺癌 | NSCLC |
| 良性肿瘤、错构瘤、纤维瘤 | BenignLungTumor |

无法匹配时标记 `NeedVerification`，提示秘书人工确认。
