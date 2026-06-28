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
4. **唯一路径**：通过 `mcp_call` 调用 `mdt_clinical_ontology_admission_full_pipeline`，传入 `{"applicationId": "<当前申请ID>"}`。该工具内部完成全流程（状态校验→驱动模式→ICD病种匹配→档案扫描→Facts提取→规则推理→矛盾检测），返回 AdmissionResultDef。**禁止**调用 `tool_search`、`mcp_help`、`mcp_status` 查找工具——直接调 mcp_call 即可。
5. 不做二次辩论。结果一旦确定，直接输出。
6. 若 pipeline 返回 `eligibilityStatus=Error`，阻断并提示"准入审核引擎异常"；不得自行回退。
7. 若加载到的 Skill 内容不含本节"快速执行原则"，说明 bundle 未刷新，必须阻断并提示重启 AgentRT，不得继续准入审核。
8. pipeline 返回的 `surfacePush` 字段已包含资格审核单推送参数，LLM 直接传递给 `await_surface`，不得自行拼装 sessionCtxParams。

## 输入与上下文

优先使用 coordinator 传入的 `SkillContextSnapshot` 或 `StageHandoff.context`。

必需：
- `applicationId`

本 Skill 不调用 `consultation_application_save`。需要进入待审查、退回、发起排期或其他 `mdtStatus` 变更时，必须交由 coordinator 或 A2UI 状态机处理。

## MCP/tool 白名单

| 工具 | 用途 |
|---|---|
| `mcp_call(name="mdt_clinical_ontology_admission_full_pipeline", params={"applicationId": ...})` | 一站式准入审核，传 applicationId 返回 AdmissionResultDef（含 surfacePush）。**禁止**用 tool_search/mcp_help/mcp_status 查找此工具 |
| `consultation_patient_profile_save` | 仅在明确需要保存画像且字段完整时使用 |

## 执行管线

调用 `mcp_call(name="mdt_clinical_ontology_admission_full_pipeline", params={"applicationId": "<applicationId>"})`，工具内部自动完成：

- 状态校验（非 `399825202` → Rejected 含原因）
- 驱动模式识别（consultationLevelCode=977578 → EMERGENCY_DRIVEN）
- ICD 编码精确匹配 →/ 前缀降级匹配（C34.301→C34.3→C34）
- ICD 未命中或 diseaseType=null → 患者档案关键词扫描（disease_configs.label_zh，带否定前缀过滤）
- Facts 提取（DiagnosisFact/StageFact/ComplexityFact/ProgressionFact/NoduleRiskFact）
- YAML 规则推理 + 矛盾检测
- 返回 AdmissionResultDef 含 eligibilityStatus / priorityLevel / reasonCodes / matchedRules / surfacePush

LLM 收到结果后直接格式化输出，不回溯、不验证、不复算。

## 最终输出：中文结论与 A2UI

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

输出格式：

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

NeedManualReview 追加一行"需人工复核原因"。Rejected 追加一行"不符合原因"。

输出结论后调用 `await_surface`，data 直接填入 pipeline 返回的 `surfacePush.sessionCtxParams`。A2UI 不可用或超时时，停止流程并提示表单暂可用；不得自动推进状态。

## 输出要求

面向用户只输出最终业务结论和下一步动作。不要输出内部阶段名、checkpoint、JSON、英文字段名、规则 ID、文件路径、状态码或执行过程。
