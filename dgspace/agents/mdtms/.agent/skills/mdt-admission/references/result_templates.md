# 准入结果模板

## 渲染规则

1. **所有面向医生的输出必须使用中文显示名**，禁止出现英文字段名或内部代码
2. 占位符渲染时，必须查阅 `enum_display.yaml` 的映射关系进行中文化：
   - 准入状态 → `eligibility_status` 映射（如 Eligible → "符合准入条件 ✓"）
   - 优先级 → `priority_level` 映射（如 Priority_High → "🔴 高优先级"）
   - 原因代码 → `reason_code` 映射的 `chat_template`（如 EMERGENCY_CONSULTATION → "急会诊准入"）
   - 事实类/字段名 → `fact_class_display` 映射（如 `StatusFact.vitalSignsUnstable` → "生命体征不稳定"，`DiagnosisFact.confirmedDiagnosis` → "确诊状态"）
3. 命中条目使用规则中文名称（`name` 字段），而非规则ID
4. 信息完整性描述使用中文，如"关键信息缺失"、"信息完整"、"部分字段缺失"

## 模板 A：Eligible / NeedManualReview

```text
【准入审核结果】
状态: {status_display}
原因: {reason_display}
优先级: {priority_display}

---

审核说明：
- 患者信息：{patient_name}，{age}岁，{gender}，ID: {patient_id}
- 诊断依据：{diagnosis_summary}
- 命中条目：{matched_rule_names}
- 准入理由：{reason_details}
- 信息完整性：{completeness}
```

NeedManualReview 追加：

```text
需人工复核原因：{manual_review_reason_text}
建议：{doctor_action_items}
处理时限：请申请医生在 {sla_hours} 小时内确认；逾期自动提醒 {escalation_target}
```

NeedManualReview(PROFILE_DISEASE_SUSPECTED) 专属渲染指引：

- `manual_review_reason_text`：申请诊断为「{initialDiagnosisName}」不在MDT病种目录中，但患者档案（{profile_match_source}）中发现疑似MDT病种（{profile_matched_disease_label}）的客观证据
- `doctor_action_items`：请核实申请诊断信息是否需要更新，或确认患者是否符合MDT准入条件后手动推进审核


## 模板 B：Rejected

```text
【准入审核结果】
状态: {status_display}
原因: {reason_display}

---

审核说明：
- 患者信息：{patient_name}，{age}岁，{gender}，ID: {patient_id}
- 诊断依据：{diagnosis_summary}
- 不符合原因：{reject_detail}
```

快速拒绝（范围预检不通过）追加：

```text
提示：该病种不在当前MDT准入病种目录范围内，如需发起会诊请选择其他会诊类型（如普通科间会诊、疑难病例会诊等）。
```

## 模板 C：数据不足

```text
准入审核无法完成：未能获取患者临床数据，请确认申请ID是否正确，或稍后重试。
```

## 模板 D：准入完成提示（info_only — 非 01/02/04 统一模板）

```text
【准入审核提示】
该申请已准入完成（当前状态：{current_status_display}），无需重复审核。
```

## 模板 E：已退回-历史结论（防御性处理无结论场景）

```text
【准入审核提示】
当前申请状态：已退回

---
{last_review_section}
{info_message}
```

`{last_review_section}` 渲染规则：
- **有历史审核结论** → 显示"上次审核结论：状态/原因/时间"
- **无历史审核结论**（手动退回）→ 显示"（该申请为手动退回，无历史审核结论）"

## 模板 F：已取消

```text
【准入审核提示】
该申请已被取消，无法执行准入审核。如需重新发起，请创建新的会诊申请。
```

## 模板 G：状态更新失败（auto_transit 专用）

```text
【准入审核提示】
当前申请状态为"待接收"，准入审核需先将状态更新为"待审查"。
状态更新失败，请稍后重试或手动更新申请状态。
```
