---
name: first-course-record-qc
description: 对首次病程记录执行书写时限、病例特点、诊断依据、鉴别诊断和诊疗计划规则。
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

# 首次病程记录质控

## 目标

对 FIRST_COURSE_RECORD 执行首次病程记录质控规则。

## 资源边界

本技能只能读取当前技能包内的 `references/...` 文件。不要读取 `master/...`、`fixtures/...`、`evaluation/...`、其他 Skill 的资源或外网资源。

必读资源：

- `references/rules.json`
- `references/rule-index.json`
- `references/rule-model.schema.json`
- `references/xml-field-normalization.json`
- `references/output-schema.json`

如果必读资源缺失，停止本技能执行并报告“技能资源缺失”，不要降级为无规则推断。

## 适用范围

仅适用于首次病程记录及与首程直接相关的首诊、诊断依据、诊疗计划内容。

- 规则数：47
- 文书类型：`FIRST_COURSE_RECORD`
- 执行模式：`cross_document`、`deterministic`、`knowledge`、`semantic`、`structured`

## 输入

- 首次病程记录结构化字段和正文段落
- 入院时间、诊断和其他相关证据摘要

## 输出

- 首次病程记录质控 finding 列表

## 执行步骤

1. 读取 references/rules.json、references/rule-index.json、references/rule-model.schema.json、references/xml-field-normalization.json 和 references/output-schema.json。
2. 优先校验书写时限、病例特点、诊断依据、鉴别诊断和诊疗计划是否完整。
3. 需要跨文书证据时只使用调用方传入的证据摘要，不自行读取其他 Skill 资源。
4. 对诊疗合理性、针对性和医学语义判断输出置信度并标记人工复核。
5. 按 output-schema 输出 findings。

## 判定要求

- 每个 finding 必须能追溯到 `references/rules.json` 中的规则；无规则依据时只输出观察或证据摘要，不输出质控问题。
- 证据必须给出字段路径或段落路径，并输出脱敏证据片段。
- `semantic`、`knowledge`、诊疗合理性、高风险或低置信度结论必须标记人工复核。
- 不得输出未脱敏患者身份信息，不得修改或写回原始病历。
