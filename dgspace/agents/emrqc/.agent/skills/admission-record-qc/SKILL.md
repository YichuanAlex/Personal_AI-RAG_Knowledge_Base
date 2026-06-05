---
name: admission-record-qc
description: 对入院记录执行完整性、时限、术语、逻辑和内涵类规则。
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

# 入院记录质控

## 目标

对 ADMISSION_RECORD 执行入院记录质控规则。

## 资源边界

本技能只能读取当前技能包内的 `references/...` 文件。不要读取 `master/...`、`fixtures/...`、`evaluation/...`、其他 Skill 的资源或外网资源。

必读资源：

- `references/rules.json`
- `references/rule-index.json`
- `references/rule-model.schema.json`
- `references/document-type-map.json`
- `references/xml-field-normalization.json`
- `references/output-schema.json`

如果必读资源缺失，停止本技能执行并报告“技能资源缺失”，不要降级为无规则推断。

## 适用范围

仅适用于已经分类为入院记录的文书；会诊记录和检查报告不得交给本技能按入院记录判定。

- 规则数：478
- 文书类型：`ADMISSION_RECORD`
- 执行模式：`cross_document`、`deterministic`、`knowledge`、`semantic`、`structured`

## 输入

- 入院记录的结构化字段和正文段落
- 可选的其他文书证据摘要

## 输出

- 入院记录质控 finding 列表

## 执行步骤

1. 读取 references/rules.json、references/rule-index.json、references/rule-model.schema.json、references/document-type-map.json、references/xml-field-normalization.json 和 references/output-schema.json。
2. 仅执行 documentType 或 primaryDocument 指向入院记录的规则。
3. 确定性和结构化规则优先使用字段、段落、时间和枚举值判定。
4. 语义、知识依赖或诊疗合理性规则必须给出置信度，必要时标记人工复核。
5. 每个 finding 输出规则 ID、来源、字段/段落、证据路径、脱敏证据、判断理由和整改建议。

## 判定要求

- 每个 finding 必须能追溯到 `references/rules.json` 中的规则；无规则依据时只输出观察或证据摘要，不输出质控问题。
- 证据必须给出字段路径或段落路径，并输出脱敏证据片段。
- `semantic`、`knowledge`、诊疗合理性、高风险或低置信度结论必须标记人工复核。
- 不得输出未脱敏患者身份信息，不得修改或写回原始病历。
