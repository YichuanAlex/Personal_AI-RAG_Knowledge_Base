---
name: discharge-record-qc
description: 对出院记录执行诊断、入出院时间、住院经过、出院医嘱和签名规则。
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

# 出院记录质控

## 目标

对 DISCHARGE_RECORD 执行出院记录质控规则。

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

仅适用于出院记录；与其他文书的一致性由调用方传入证据或交给跨文书一致性技能。

- 规则数：48
- 文书类型：`DISCHARGE_RECORD`
- 执行模式：`cross_document`、`deterministic`、`knowledge`、`structured`

## 输入

- 出院记录结构化字段和正文段落
- 可选的入院、首页、检查和医嘱证据摘要

## 输出

- 出院记录质控 finding 列表

## 执行步骤

1. 读取 references/rules.json、references/rule-index.json、references/rule-model.schema.json、references/xml-field-normalization.json 和 references/output-schema.json。
2. 校验出院诊断、入院诊断、入出院时间、住院经过、出院医嘱、转归和签名完整性。
3. 对出院前同意出院、诊断前后一致等需要多文书证据的规则，使用输入证据摘要定位判断。
4. 语义或医学合理性问题标记人工复核。
5. 输出可追溯到字段或段落的 findings。

## 判定要求

- 每个 finding 必须能追溯到 `references/rules.json` 中的规则；无规则依据时只输出观察或证据摘要，不输出质控问题。
- 证据必须给出字段路径或段落路径，并输出脱敏证据片段。
- `semantic`、`knowledge`、诊疗合理性、高风险或低置信度结论必须标记人工复核。
- 不得输出未脱敏患者身份信息，不得修改或写回原始病历。
