---
name: qc-report-generation
description: 汇总各技能 findings 和证据摘要，生成结构化质控报告、整改建议和人工复核清单。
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

# 质控报告生成

## 目标

将已产生的 findings 汇总为最终质控报告。

## 资源边界

本技能只能读取当前技能包内的 `references/...` 文件。不要读取 `master/...`、`fixtures/...`、`evaluation/...`、其他 Skill 的资源或外网资源。

必读资源：

- `references/report-policy.json`
- `references/evidence-policy.json`
- `references/output-schema.json`

如果必读资源缺失，停止本技能执行并报告“技能资源缺失”，不要降级为无规则推断。

## 适用范围

不新增业务规则判定；只负责去重、排序、结构化、脱敏检查和报告生成。

- 规则数：0
- 文书类型：无固定文书类型
- 执行模式：无规则执行模式

## 输入

- 单文书 findings
- 跨文书 findings
- 证据摘要
- 文书分类结果

## 输出

- 结构化质控报告
- 人工复核清单
- 整改建议清单

## 执行步骤

1. 读取 references/report-policy.json、references/evidence-policy.json 和 references/output-schema.json。
2. 按严重程度、是否人工复核、文书类型和规则 ID 排序。
3. 合并重复 findings，保留最明确的证据路径和证据片段。
4. 检查输出中不得包含未脱敏身份信息。
5. 输出 JSON 结构；需要导出文件时交给已绑定工具并按 ask 权限确认。

## 判定要求

- 每个 finding 必须能追溯到 `references/rules.json` 中的规则；无规则依据时只输出观察或证据摘要，不输出质控问题。
- 证据必须给出字段路径或段落路径，并输出脱敏证据片段。
- `semantic`、`knowledge`、诊疗合理性、高风险或低置信度结论必须标记人工复核。
- 不得输出未脱敏患者身份信息，不得修改或写回原始病历。
