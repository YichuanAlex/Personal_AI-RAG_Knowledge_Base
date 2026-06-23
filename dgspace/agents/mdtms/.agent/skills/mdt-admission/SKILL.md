---
name: "mdt-admission"
description: "MDT准入审核Skill。基于applicationId完成资格审核业务分析、病种确认、准入规则查表、质量门控和中文结论输出。触发词：准入审核、MDT准入、准入评估、admission review。"
---

# MDT 准入审核 Skill

## 目标

基于 `applicationId` 在 `399825202` 待审查状态下完成一次准入审核，输出 Eligible / NeedManualReview / Rejected 的中文业务结论。Skill 不执行 `mdtStatus` 写回；资格审核入口、退回、发起排期等状态动作由 coordinator 或 A2UI 按状态机执行。

## 快速执行原则

1. 最终结论前全程静默：不得向用户输出进度、阶段名、事实表、规则表、JSON、规则 ID 或文件路径。
2. 不调用 `todowrite`；不要创建任务清单、不要更新步骤进度。
3. 不复述病历全文；只使用 `SkillContextSnapshot` / MCP 返回中的关键字段，在内部保留一句证据摘要。
4. 不写未命中规则列表；`null + eq/in/regex/gte/lte` 直接失败，跳过该规则。
5. 不做二次辩论。一旦 `diseaseType`、`facts`、`finalDecision` 已确定，直接进入下一步。
6. 完整审核只从 `399825202` 开始。若收到 `399825201`，说明 coordinator 尚未完成资格审核入口状态推进，必须停止并提示先进入资格审核，不得由本 Skill 写状态。
7. 典型完整审核最多 6 次 reference read：路由/驱动配置、病种确认两个配置、规则查表两个规则文件。所有路径必须原样包含 `references/` 前缀；禁止用 glob/find 搜索配置文件。只有阻断、冲突或字段不清时才额外读取校验文件。
8. 若加载到的 Skill 内容不含本节“快速执行原则”和 `references/schema/state_routing.yaml`，说明 bundle 未刷新，必须阻断并提示重启 AgentRT，不得继续准入审核。
9. 内部推理限长：每轮工具后只保留下一步动作所需的 1-3 行短结论；禁止展开字段逐项说明、失败规则清单、质量门控清单。
10. 事实与规则阶段使用紧凑变量态：`facts={...}; hits=[中文规则名]; finalDecision=...`。只记录命中规则中文名，不列规则 ID、不列未命中/失败理由。

## 输入与上下文

优先使用 coordinator 传入的 `SkillContextSnapshot` 或 `StageHandoff.context`。

必需：
- `applicationId`

可复用：
- application 摘要
- patientProfile 摘要
- `diseaseType` / `driveMode`（若已给出则不重算）

快照缺字段时只补查缺失项。已有完整快照时，禁止重复调用 `consultation_application_get_by_id` 或 `consultation_patient_profile_find_by_application` 做确认。患者画像只能在确认当前为 `399825202` 后读取。

本 Skill 不调用 `consultation_application_save`。需要进入待审查、退回、发起排期或其他 `mdtStatus` 变更时，必须交由 coordinator 或 A2UI 状态机处理。

## MCP/tool 白名单

| 工具 | 用途 |
|---|---|
| `consultation_application_get_by_id` | 获取申请并确认当前状态 |
| `consultation_patient_profile_find_by_application` | 按申请获取患者画像 |
| `consultation_patient_profile_save` | 仅在明确需要保存画像且字段完整时使用 |
| `ontology_match_disease_type` | 可选：病种识别不确定时使用 |
| `ontology_validate_facts` | 可选：facts 结构不确定或出现冲突时使用 |
| `ontology_check_admission_workflow` | 可选：流程状态不确定时使用 |

## Reference 读取边界

以下路径均相对于 Skill 根目录 `skills/mdt-admission/`，读取时必须使用表中完整路径。

| 阶段 | 允许读取 |
|---|---|
| 状态兜底 | 状态不确定或非 `399825202` 时才读 `references/schema/state_routing.yaml` |
| 驱动模式 | `references/ruleset/mapping/drive_mode_config.yaml`；仅在已处于 `399825202` 后读取 |
| 病种确认 | `references/ruleset/mapping/icd_mapping.yaml`、`references/ruleset/mapping/disease_configs.yaml` |
| 规则查表 | `references/ruleset/mapping/rules/common_rules.yaml` + `references/ruleset/mapping/rules/{DISEASE}_rules.yaml`；STATUS_DRIVEN 时只读 `references/ruleset/mapping/rules/status_driven_rules.yaml` |
| 异常校验 | 仅在 facts 冲突、类型不明、黄灯触发时读取 `references/schema/admission_facts.schema.json`、`references/schema/validation_policy.yaml`、`references/ruleset/mapping/manual_review_config.yaml` |
| 输出兜底 | 仅当内置中文映射不足时读取 `references/ruleset/mapping/enum_display.yaml` |

禁止为“再确认”读取索引、checkpoint 模板、算法说明、预算说明、旧参考手册或已读配置。禁止 glob/find 搜索 reference 文件；路径不存在即阻断并报告配置错误。规则运算算法与输出模板以内联规则为准。

## 执行管线

### 内部阶段 A：状态校验与审核入口

1. 从快照读取 application；缺失才调用 `consultation_application_get_by_id`。
2. 当前状态为 `399825201`：停止审核，提示需要先由 coordinator 进入资格审核；不得读取患者画像、不得读取规则 reference、不得写状态。
3. 当前状态为 `399825202`：进入完整审核；若患者画像缺失，此时才调用 `consultation_patient_profile_find_by_application`。
4. 其他状态：读取 `references/schema/state_routing.yaml` 后输出当前状态不适合准入审核。
5. 已处于 `399825202` 后，读取 `references/ruleset/mapping/drive_mode_config.yaml` 确定 DISEASE_DRIVEN / STATUS_DRIVEN。

### 内部阶段 B：病种确认

1. ICD-10 先按精确匹配，再按前缀由长到短匹配，例如 `C34.301 -> C34.3 -> C34`。
2. ICD 命中且 `disease_type` 有值：采用该病种。
3. ICD 命中但 `disease_type=null`：只扫描患者摘要中的诊断、影像、病理/检验关键词，匹配 `disease_configs.label_zh`。唯一命中亚型则采用；否则 NeedManualReview。
4. ICD 未命中：按 `disease_configs.label_zh` 扫描申请诊断和患者摘要。无命中则 Rejected(OUT_OF_SCOPE)。
5. `diseaseType` 和 `scopeDecision` 确定后不回溯。
6. 内部只保留一行：`diseaseType=...; scope=...; evidence=...`，不展开 ICD 尝试过程或候选病种列表。

### 内部阶段 C：事实提取与规则查表

在同一执行段内完成，不向用户输出；内部不得超过三行：一行 facts、一行 hits、一行 finalDecision。

1. DISEASE_DRIVEN 只读 `references/ruleset/mapping/rules/common_rules.yaml` 与 `references/ruleset/mapping/rules/{diseaseType}_rules.yaml`。STATUS_DRIVEN 只读 `references/ruleset/mapping/rules/status_driven_rules.yaml`。
2. 只提取规则条件实际需要的 facts；无证据填 `null`。
3. 条件运算：
   - `eq`：事实值等于目标值才命中；`null` 失败。
   - `in`：事实值在列表中才命中；`null` 失败。
   - `regex`：事实字符串匹配才命中；`null` 失败。
   - `gte/lte`：数值满足才命中；`null` 失败。
4. 一条规则全部条件满足才 HIT；任一条件失败立即跳下一条，不记录失败原因。
5. 命中汇总：
   - 无 HIT：若范围预检已 out_of_scope 则 Rejected，否则 NeedManualReview。
   - 有 HIT：`eligibility_status` 取命中规则结论；`priority_level` 取最高档（Priority_High > Priority_Normal）；`primary_reason_code` 取达到最高优先级且规则 priority 最大的命中规则；`matched_rule_names` 只保留中文 name。

### 内部阶段 D：质量门控

默认做轻量门控，不开长篇 schema 口述：

1. facts 字段值只允许 boolean / string / number / null。
2. 互斥事实冲突、关键事实来源不明、病种无法唯一确认、患者摘要与申请诊断明显矛盾时，转 NeedManualReview。
3. 影像中“考虑/可能”可用于疑诊；若没有病理确诊，不因此单独黄灯。
4. 只有出现结构不清、冲突或黄灯时，才读取 schema / validation / manual_review 配置或调用 `ontology_validate_facts`。
5. 无黄灯则 `finalDecision = preliminaryDecision`。

### 最终输出：中文结论与 A2UI

本步是唯一允许面向用户输出的步骤。

内置中文映射：
- Eligible：符合准入条件
- NeedManualReview：需人工复核
- Rejected：不符合准入条件
- Priority_High：高优先级
- Priority_Normal：普通优先级
- DIAGNOSIS_MATCH：疑诊或确诊匹配
- STAGE_DECISION：分期治疗决策需求
- COMPLEX_SCENARIO：复杂特殊场景
- RECURRENCE_OR_PROGRESSION：复发或进展
- HIGH_RISK_NODULE：高危结节需多学科讨论
- OUT_OF_SCOPE：不属于当前 MDT 病种目录
- DISEASE_TYPE_PENDING_CONFIRMATION：病种待确认

输出格式保持简短：

```text
【准入审核结果】
状态：{中文状态}
原因：{中文原因}
优先级：{中文优先级}

审核说明：
- 患者信息：{姓名}，{年龄}，{性别}
- 诊断依据：{一句中文摘要}
- 命中条目：{中文规则名，最多3条}
- 下一步：请在资格审核单中确认通过、复核或退回；确认通过后仍需发起排期才会进入专家排期。
```

NeedManualReview 追加一行“需人工复核原因”。Rejected 追加一行“不符合原因”。

输出结论后调用 `await_surface(surfaceId=”illness_summary”, formId=”1.资格审核单”, data={“applicationId”: 申请ID, “encounterId”: 就诊ID, “modifierBy”: 当前登录用户ID}, header=”资格审核”)`。**必须将模板 `sessionCtxParams` 全部字段传入 `data`**（applicationId、encounterId、modifierBy），禁止只传部分字段，否则表单加载和操作 API 会因参数缺失而失败。A2UI 不可用或超时时，停止流程并提示表单暂可用；不得自动推进到 `399825203/399825204`。资格审核单”通过”确认审核结论并将状态推进至 `399825203`（待排期）；”退回”由 A2UI 或 coordinator 状态机在明确原因后写入 `399825204`。

## 输出要求

面向用户只输出最终业务结论和下一步动作。不要输出内部阶段名、checkpoint、JSON、英文字段名、规则 ID、文件路径、状态码或执行过程。
