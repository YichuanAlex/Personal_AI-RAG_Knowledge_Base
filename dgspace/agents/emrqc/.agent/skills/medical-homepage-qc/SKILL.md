---
name: medical-homepage-qc
description: 对病案首页执行首页字段完整性、编码、诊断和费用/住院信息规则。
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

# 病案首页质控

## 目标

对 MEDICAL_RECORD_HOME 执行病案首页质控规则。

## 资源边界

本技能只能读取当前技能包内的 `references/...` 文件。不要读取 `master/...`、`fixtures/...`、`evaluation/...`、其他 Skill 的资源或外网资源。

必读资源：

- `references/rules.json`
- `references/rule-index.json`
- `references/rule-model.schema.json`
- `references/output-schema.json`

如果必读资源缺失，停止本技能执行并报告“技能资源缺失”，不要降级为无规则推断。

## 适用范围

仅适用于病案首页字段；不直接修改首页数据。

- 规则数：9
- 文书类型：`MEDICAL_RECORD_HOME`
- 执行模式：`cross_document`

## 输入

- 病案首页结构化字段
- 可选的出院诊断、手术、住院天数等证据摘要

## 输出

- 病案首页质控 finding 列表

## 执行步骤

1. 读取 references/rules.json、references/rule-index.json、references/rule-model.schema.json 和 references/output-schema.json。
2. 优先校验必填项、编码、诊断、出入院日期、住院天数和首页关键字段。
3. 首页与出院记录不一致时使用输入证据摘要，必要时交给跨文书一致性技能。
4. 编码或医学含义不确定时标记人工复核。
5. 输出字段级 evidence path 和整改建议。

## 判定要求

- 每个 finding 必须能追溯到 `references/rules.json` 中的规则；无规则依据时只输出观察或证据摘要，不输出质控问题。
- 证据必须给出字段路径或段落路径，并输出脱敏证据片段。
- `semantic`、`knowledge`、诊疗合理性、高风险或低置信度结论必须标记人工复核。
- 不得输出未脱敏患者身份信息，不得修改或写回原始病历。
