---
name: outpatient-record-qc
description: 对门诊病历执行主诉、现病史、诊断、处置、签名和门诊时限规则。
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

# 门诊病历质控

## 目标

对门诊病历执行门诊质控规则。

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

用于门诊病历质控；不纳入住院六类文书分类时，可作为门诊专项能力独立绑定。

- 规则数：43
- 文书类型：`ADMISSION_RECORD`、`EXAM_REPORT`、`MEDICAL_RECORD_HOME`
- 执行模式：`cross_document`、`deterministic`、`semantic`、`structured`

## 输入

- 门诊病历结构化字段和正文段落

## 输出

- 门诊病历质控 finding 列表

## 执行步骤

1. 读取 references/rules.json、references/rule-index.json、references/rule-model.schema.json、references/xml-field-normalization.json 和 references/output-schema.json。
2. 校验主诉、现病史、诊断、处置、用药、签名和上级医师签名等门诊规则。
3. 只使用门诊病历自身字段和调用方传入的必要证据摘要。
4. 诊疗合理性或知识依赖规则标记人工复核。
5. 输出字段级或段落级 finding。

## 判定要求

- 每个 finding 必须能追溯到 `references/rules.json` 中的规则；无规则依据时只输出观察或证据摘要，不输出质控问题。
- 证据必须给出字段路径或段落路径，并输出脱敏证据片段。
- `semantic`、`knowledge`、诊疗合理性、高风险或低置信度结论必须标记人工复核。
- 不得输出未脱敏患者身份信息，不得修改或写回原始病历。
