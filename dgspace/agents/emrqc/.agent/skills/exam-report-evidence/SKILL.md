---
name: exam-report-evidence
description: 从检查、影像和放射报告中抽取检查所见、结论、检查时间和异常提示，作为质控证据源。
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

# 检查影像报告证据抽取

## 目标

对 EXAM_REPORT 抽取证据，并执行检查报告自身规则。

## 资源边界

本技能只能读取当前技能包内的 `references/...` 文件。不要读取 `master/...`、`fixtures/...`、`evaluation/...`、其他 Skill 的资源或外网资源。

必读资源：

- `references/evidence-policy.json`
- `references/rules.json`
- `references/rule-index.json`
- `references/rule-model.schema.json`
- `references/output-schema.json`

如果必读资源缺失，停止本技能执行并报告“技能资源缺失”，不要降级为无规则推断。

## 适用范围

用于 CT、MRI、放射、超声等检查报告，不按病程或入院记录规则误判。

- 规则数：129
- 文书类型：`ADMISSION_RECORD`、`DISCHARGE_RECORD`、`EXAM_REPORT`、`FIRST_COURSE_RECORD`
- 执行模式：`cross_document`、`deterministic`、`knowledge`、`semantic`、`structured`

## 输入

- 检查/影像报告 XML、字段和正文段落

## 输出

- 检查报告证据摘要
- 检查报告自身 finding 列表

## 执行步骤

1. 读取 references/evidence-policy.json、references/rules.json、references/rule-index.json、references/rule-model.schema.json 和 references/output-schema.json。
2. 抽取检查项目、检查时间、检查所见、报告结论、异常提示和报告医师。
3. 只对检查报告自身规则输出 finding；诊断是否采纳、病情是否一致由跨文书一致性技能判定。
4. 证据片段必须脱敏，并保留字段或段落路径。
5. 输出证据摘要供其他技能使用。

## 判定要求

- 每个 finding 必须能追溯到 `references/rules.json` 中的规则；无规则依据时只输出观察或证据摘要，不输出质控问题。
- 证据必须给出字段路径或段落路径，并输出脱敏证据片段。
- `semantic`、`knowledge`、诊疗合理性、高风险或低置信度结论必须标记人工复核。
- 不得输出未脱敏患者身份信息，不得修改或写回原始病历。
