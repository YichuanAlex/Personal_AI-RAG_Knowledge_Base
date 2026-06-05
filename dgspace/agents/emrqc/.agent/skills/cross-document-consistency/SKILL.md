---
name: cross-document-consistency
description: 比较入院记录、首次病程、出院记录、病案首页、会诊和检查报告之间的诊断、时间、病情和证据一致性。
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

# 跨文书一致性质控

## 目标

对多份文书执行 cross_document 规则。

## 资源边界

本技能只能读取当前技能包内的 `references/...` 文件。不要读取 `master/...`、`fixtures/...`、`evaluation/...`、其他 Skill 的资源或外网资源。

必读资源：

- `references/rules.json`
- `references/rule-index.json`
- `references/rule-model.schema.json`
- `references/document-type-map.json`
- `references/output-schema.json`

如果必读资源缺失，停止本技能执行并报告“技能资源缺失”，不要降级为无规则推断。

## 适用范围

仅处理调用方传入的多文书结构化结果和证据摘要，不自行读取其他 Skill 资源。

- 规则数：190
- 文书类型：`ADMISSION_RECORD`、`DISCHARGE_RECORD`、`EXAM_REPORT`、`FIRST_COURSE_RECORD`、`MEDICAL_RECORD_HOME`
- 执行模式：`cross_document`

## 输入

- 多文书分类结果
- 各文书结构化字段
- 会诊和检查报告证据摘要
- 单文书 findings

## 输出

- 跨文书一致性 finding 列表

## 执行步骤

1. 读取 references/rules.json、references/rule-index.json、references/rule-model.schema.json、references/document-type-map.json 和 references/output-schema.json。
2. 匹配 primaryDocument、secondaryDocument、section 和 field 指向的跨文书规则。
3. 比较诊断、时间、病情变化、辅助检查、会诊意见、出院医嘱和首页字段。
4. 证据不足时输出“无法判定/需人工复核”，不要编造缺失文书内容。
5. 输出双方证据路径、差异说明、判断理由和整改建议。

## 判定要求

- 每个 finding 必须能追溯到 `references/rules.json` 中的规则；无规则依据时只输出观察或证据摘要，不输出质控问题。
- 证据必须给出字段路径或段落路径，并输出脱敏证据片段。
- `semantic`、`knowledge`、诊疗合理性、高风险或低置信度结论必须标记人工复核。
- 不得输出未脱敏患者身份信息，不得修改或写回原始病历。
