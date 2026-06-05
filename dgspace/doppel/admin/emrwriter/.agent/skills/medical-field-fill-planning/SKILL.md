---
name: medical-field-fill-planning
description: 将草稿段落映射到 XML 字段和控件，生成可预览、可确认的字段级回填计划。
metadata:
  category: null
  trigger: null
  tags: []
  priority: 10
  model: null
  model_fallback: null
  model_capability: []
  requires_mcp: []
  requires_skill: []
  system_prompt: null
  hidden: false
  agents: []
  version: 1.0.0
---

# 病历字段回填计划

## 目标

把已生成并规范化的病历草稿映射到 XML 字段、段落和控件，形成字段级回填计划，供医生预览和确认。

## 资源边界

本技能只能读取当前技能包内的 `references/...` 文件。不要读取 `master/...`、`fixtures/...`、`evaluation/...`、其他 Skill 的资源或外网资源。

必读资源：

- `references/field-fill-policy.json`
- `references/field-fill-plan.schema.json`
- `references/xml-field-normalization.json`
- `references/document-type-map.json`
- `references/protected-field-policy.json`

如果必读资源缺失，停止本技能执行并报告“技能资源缺失”，不要降级为按字段名模糊覆盖。

## 适用范围

适用于入院记录、首次病程记录、出院记录、会诊意见记录、门诊病历和病案首页的字段建议映射。

- 规则数：0
- 文书类型：所有已支持文书类型
- 执行模式：字段映射与回填规划

## 输入

- 已解析 XML 字段列表、字段路径和控件属性
- 标准文书类型
- 草稿段落和来源映射
- 既有字段值
- 字段保护策略和必填策略

## 输出

- 字段回填计划 `fieldFillPlan`
- 每个字段的 `oldValue`、`proposedValue`、`sourceEvidence`、`confidence`
- `operation`：`insert`、`replace` 或 `skip`
- `requiresDoctorConfirmation`
- 不可回填或需人工处理的阻断项

## 执行步骤

1. 读取 field-fill-policy、field-fill-plan.schema、xml-field-normalization、document-type-map 和 protected-field-policy。
2. 校验字段列表是否包含稳定路径、字段名、旧值、控件类型和可编辑属性；缺失时标记低置信度。
3. 按稳定字段路径、数据元编码、字段名、段落别名、可见标签的优先级匹配草稿段落。
4. 对签名、审核、创建人、创建时间、修改时间、质控字段等保护字段一律 `skip`。
5. 对已有值不为空的字段，默认不覆盖；确需替换时标记 `requiresDoctorConfirmation=true`。
6. 对诊断、出院医嘱、手术操作、病案首页编码等高风险字段，必须要求医生确认。
7. 输出符合 field-fill-plan.schema 的回填计划，不生成 XML patch。

## 判定要求

- 不得直接修改 XML，不得保存文件，不得写回 EMR。
- 不得覆盖签名、审核、时间戳、创建人和系统字段。
- 不得把低置信度字段匹配作为自动回填。
- 字段建议必须保留来源证据；没有来源的建议必须进入医生确认项。
- 所有高风险字段即使来源充分，也必须医生确认。
