---
name: "mdt-admission"
description: "MDT准入审核Skill。执行准入审核流程：基于applicationId获取患者数据、识别准入驱动模式（病种驱动/状态驱动-急会诊）、范围预检、提取事实、校验与门控、规则推理，输出Eligible/NeedManualReview/Rejected结论。触发词：准入审核、MDT准入、准入评估、admission review。当以下场景发生时使用：(1) 医生从工作台点击「准入审核」同步触发，(2) 申请状态进入「待准入」由队列消费者事件触发，(3) 规则版本升级后定时补跑失败或待复核记录。不得用于：查看申请状态、编辑患者信息或其他非准入审核操作。"
---

# MDT准入审核Skill

## 目标

基于 `applicationId` 完成一次准入审核，支持两种准入驱动模式（病种驱动、状态驱动/急会诊）。

## 全局约束

1. 不得编造患者或申请数据，仅使用 MCP 返回的真实数据
2. 仅允许调用 MCP 白名单内的工具（见下方白名单段），白名单之外一律禁止
3. 不得让 LLM 直接做准入裁决，必须按 YAML 规则文件的条件运算得出结论
4. 仅向用户输出 Step6 最终结论，禁止输出任何中间过程。所有推理在内部完成，用户只看到渲染后的中文结论

## 思维效率约束

1. **配置权威性**：`icd_mapping` 中 `disease_type` 有值时具有最高权威，LLM不得用推理推翻；`disease_configs` 词表的 `label_zh` 匹配结果为第二权威
2. **直接采用原则**：当配置明确给出结果时，直接采用，不需要"考虑"、"分析"或"重新审视"
3. **置信度不可上调**：置信度一经设定不得自行上调以规避黄灯门控；若有疑问保持原值或下调
4. **紧凑提取原则**：事实提取按 `field_hints` 快速判定，不讨论每个字段该取什么值
5. **不确定措辞归因原则**：兜底不确定模式词（"倾向"/"考虑"/"疑似"/"待排"/"不除外"等）不得仅因出现在患者档案文本中就机械触发黄灯。必须判断：该措辞是否出现在高影响字段的**判定依据来源**中，以及该判定依据是否有更高权威来源给出确定性结论覆盖。若不确定措辞存在于非判定依据来源、或已被更高权威来源覆盖，则视为已解决，不触发黄灯
6. **配置遵循原则**：`profile_scan_config` 是扫描行为的权威配置。LLM必须严格按照配置执行扫描，不得自行决定扫描哪些字段或调整扫描顺序。配置中未列出的字段不得扫描，不得以兜底原则措辞推翻配置限定的字段列表。

## 输入

- `applicationId`

## 参考文件按需加载

以下文件路径均相对于 `references/` 目录。路径层级与实际目录结构一致：`schema/`、`ruleset/rule_index.yaml`、`ruleset/mapping/`、`ruleset/mapping/rules/`。禁止一次性全部读取，按步骤按需加载：

| 步骤 | 需加载文件（路径相对于 `references/`） |
|------|-----------|
| Step1 | `schema/state_routing.yaml`、`ruleset/mapping/drive_mode_config.yaml` |
| Step2 | `ruleset/mapping/icd_mapping.yaml`、`ruleset/mapping/disease_configs.yaml` |
| Step3-4 | `ruleset/rule_index.yaml`，按病种按需加载 `ruleset/mapping/rules/common_rules.yaml` + `{DISEASE}_rules.yaml`（含提取策略）或 `ruleset/mapping/rules/status_driven_rules.yaml`（含提取策略） |
| Step5 | `schema/admission_facts.schema.json`；校验失败时加载 `schema/validation_policy.yaml`、`ruleset/mapping/manual_review_config.yaml` |
| Step6 | `ruleset/mapping/enum_display.yaml`、`result_templates.md` |

异常场景：`reference.md`（错误码定义）

### MCP白名单（见全局约束#2：仅以下工具可调用）

- 主路径：`consultation_application_get_by_id` / `consultation_patient_profile_find_by_application` / `consultation_application_save` / `consultation_patient_profile_save`
- 增强路径（可选）：`ontology_match_disease_type` / `ontology_validate_facts` / `ontology_check_admission_workflow`

文件读取范围：`references/*`。禁止：全量加载规则目录、跳过质量门控。

## Step1: 数据获取与准入模式识别

1. `consultation_application_get_by_id(applicationId)`
2. `consultation_patient_profile_find_by_application(applicationId)`

任一返回空数据 → 直接跳至 Step6 输出数据不足提示并结束。

### 状态路由

查询 `state_routing.yaml` 确定行为策略：

| action | 行为 |
|--------|------|
| `full_pipeline` | 执行 Step2~Step6 |
| `auto_transit` | 先 `consultation_application_save` 更新 mdtStatus 为 transit_to 值；成功→Step2~Step6；失败→直接跳至 Step6 输出状态更新失败提示并结束 |
| `info_only` | 直接 Step6 输出信息性提示，跳过 Step2~Step5 |
| 未匹配 | 使用 `_default` 配置 |

### 驱动模式识别

查询 `drive_mode_config.yaml` 确定驱动模式。

状态路由与驱动模式两者独立——路由决定从哪一步开始，驱动模式决定执行哪些规则。

⚠ 仅 full_pipeline / auto_transit 且 write_back=true 时允许 Step6 状态回写。info_only 输出流程状态提示，不是审核结论。

## Step2: 范围预检

### STATUS_DRIVEN

跳过范围预检，直接进入 Step3。

### DISEASE_DRIVEN

按 `icd_mapping.yaml` + `disease_configs.yaml` + `drive_mode_config.yaml` 的 `scope_precheck` 执行三层预检：

1. **ICD命中且 `disease_type` 有值** → 直接采用病种代码，进入 Step3。**不得推翻此结果。**
2. **ICD命中但 `disease_type=null`** → 用患者档案临床文本 + `disease_configs` 的 `label_zh` 词表做文本匹配确定亚型：
   - 亚型确定 → Step3
   - 亚型无法确定 → NeedManualReview(DISEASE_TYPE_PENDING_CONFIRMATION)
   - ⚠ 匹配范围仅限于患者档案临床文本，不扩展到外部知识
3. **ICD无命中** → 用 `disease_configs` 的 `label_zh` 对 `initialDiagnosisName` 做文本匹配：
   - 唯一命中 → Step3
   - 仅命中专科 → 同步骤2流程
   - 完全无命中 → 若 `scope_precheck.profile_scan_fallback=true`，按 `profile_scan_config` 声明的字段和优先级扫描患者档案中是否包含 `disease_configs` 的 `label_zh` 关键词。⚠ 执行档案扫描前必须重新读取 `drive_mode_config.yaml` 的 `profile_scan_config` 段，禁止使用记忆中的旧版字段列表：
     - 按优先级从高到低依次扫描所有配置字段，汇总命中结果
     - 档案命中具体病种 → 记录识别的病种代码用于审核说明，直接进入 Step6 输出 NeedManualReview(PROFILE_DISEASE_SUSPECTED)，跳过 Step3~Step5
     - 档案仅命中专科（未确定具体病种） → NeedManualReview(PROFILE_DISEASE_SUSPECTED)，直接 Step6，跳过 Step3~Step5
     - 档案也未命中 → Rejected(OUT_OF_SCOPE) 直接 Step6 输出（跳过 Step3~Step5）

⚠ 快速拒绝路径（ICD+文本+档案均无命中）：该患者申请诊断不在MDT病种目录且档案中无相关客观证据，无需进一步事实提取、质量门控和规则推理，直接跳至 Step6 输出 Rejected(OUT_OF_SCOPE)

## Step3: 规则推理

1. 读取 `rule_index.yaml`，按驱动模式按需加载规则文件（含提取策略）：
   - DISEASE_DRIVEN：`common_rules.yaml`（含公共提取策略） + `{DISEASE}_rules.yaml`（含病种专属提取策略）
   - STATUS_DRIVEN：仅 `status_driven_rules.yaml`（含急会诊提取策略）
2. 仅执行 `enabled=true` 的规则，条件运算：`eq` / `in` / `regex` / `gte` / `lte`
3. 结果归并：
   - 门控已触发 → NeedManualReview
   - 命中任一准入规则 → Eligible
   - 明确超出范围 → Rejected
   - 其余 → NeedManualReview

⚠ 规则隔离：不同驱动模式的规则文件互不交叉执行。`common_rules.yaml` 的 `disease_type: "*"` 仅表示"所有已配置MDT病种"，不是"所有疾病"。

## Step4: 事实提取

按已加载的规则文件中 `extraction` 段确定提取策略（公共项继承 `common_rules.yaml`，病种专属项覆盖差异）：
- DISEASE_DRIVEN：使用对应病种 `extraction` 段（含 `field_hints` 字段级快速判定）
- STATUS_DRIVEN：使用 `status_driven_rules.yaml` 的 `extraction` 段

内部产出：facts + ambiguity标记。**禁止向用户输出这些内部产物。**

约束：仅提取规则需要的字段；不确定值填 null；不得直接输出准入结论。

⚠ **证据来源标注**：对高影响字段（`manual_review_config.yaml` 中的 `high_impact_fields`），提取时需内部标注该字段值的判定依据来源（如"病理报告/免疫组化"或"影像报告"）。此标注仅供 Step5 黄灯门控归因判定使用，禁止向用户输出。

### ambiguity_report 简化规则

仅对 `is_ambiguous=true` 的字段创建 AmbiguityItem 条目（含 reason + confidence），非歧义字段无需逐一生成条目。不确定字段在 facts 中标注 `ambiguous: true`，与 `validation_policy.yaml` 的关键字段列表交叉检查。

## Step5: 质量门控

合并 Schema校验 + 黄灯门控，作为规则推理结论的最终质量屏障——若黄灯触发，覆盖 Step3 的 Eligible/Rejected 结论为 NeedManualReview。

### 5.1 Schema校验

使用 `admission_facts.schema.json` 校验 facts 结构。校验失败时查阅 `validation_policy.yaml` 执行失败策略：
- 关键字段缺失/类型错误 → NeedManualReview(SCHEMA_VALIDATION_FAILED)
- 非关键字段问题 → 移除并继续

### 5.2 黄灯门控

按 `manual_review_config.yaml` 执行。每条门控规则均需经过**不确定措辞归因判定**，而非机械文本匹配：

1. **关键字段 ambiguous=true 且置信度低于阈值** → NeedManualReview
2. **高影响字段命中兜底不确定模式** → 执行三步归因判定：
   - **定位**：该不确定措辞出现在哪个患者档案字段/来源中？
   - **归因**：该来源是否是该高影响字段的判定依据？还是非相关来源？
   - **覆盖**：该高影响字段的判定依据来源是否已给出确定性结论？
   - 判定结果：
     - 不确定措辞存在于**非判定依据来源** → 视为已解决，不触发
     - 不确定措辞存在于判定依据来源，但**更高权威来源已给出确定性结论** → 视为已解决，不触发
     - 不确定措辞存在于判定依据来源，**且无更高权威来源覆盖** → NeedManualReview
3. **互斥证据冲突** → NeedManualReview

⚠ **权威层级**（从高到低）：病理报告/免疫组化 > 影像报告 > 实验室检查 > 临床概要 > 初步诊断名称

⚠ **判定依据定义**：对于某高影响字段，"判定依据来源"是指患者档案中直接决定该字段值的来源。例如 confirmedDiagnosis 的判定依据是病理报告/免疫组化，而非临床概要中的描述性文字；clinicalStageValue 的判定依据是影像报告中的转移灶描述，而非淋巴结性质的定性措辞——前提是该定性措辞不影响分期的核心判定逻辑（参考各病种规则文件的分期定义注释和 `field_hints`）。

触发黄灯时覆盖 Step3 结果归并中的 Eligible/Rejected 结论，直接判定为 NeedManualReview。

## Step6: 结果输出

使用 `result_templates.md` 渲染最终中文文案。枚举映射查阅 `enum_display.yaml`。

**中文化硬约束**：
- 所有内部标识符替换为中文显示名
- 命中条目使用规则中文名称（`name` 字段）
- 信息完整性描述使用中文，禁止出现 "null"、"confidence 0.0" 等技术术语

⚠ **输出前自检：确认回复中不包含 Step标记、JSON结构、置信度数值、英文字段名、内部代码、文件路径、规则ID。如有，删除后再输出。**

## Step7: A2UI 表单输出

准入审核完成后（Eligible / NeedManualReview），调用 await_surface 展示资格审核单并阻塞等待用户操作：

调用 await_surface 工具：
- surfaceId: `illness_summary`
- formId: `1.资格审核单`

调用后停止生成任何文本，等待用户点击"通过"或关闭表单。
⚠ 约束：不要同时输出 ```a2ui-form 代码块，await_surface 会自动渲染表单。

⚠ 约束：Step7 必须在 Step6 结论输出之后执行。info_only 路径不执行 Step7。

## 状态回写

准入结论确定后，若路由配置 write_back=true：
- Eligible → `consultation_application_save` 更新 mdtStatus 为待排期（399825203）
- NeedManualReview → 保持待审查（399825202）
- Rejected → `consultation_application_save` 更新 mdtStatus 为已退回（399825204）